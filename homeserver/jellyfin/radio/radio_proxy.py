#!/usr/bin/env python3
"""한국 라디오 → Jellyfin Live TV(M3U 튜너) 중계기. 표준 라이브러리만 사용.

  GET /playlist.m3u      Jellyfin 이 읽는 채널 목록 (최근 점검에서 실패한 채널은 자동 제외)
  GET /ch/<id>.m3u8      HLS 채널: 재생할 때마다 방송사에서 주소를 받아(토큰 포함) 재생목록을 돌려준다
                         (상대 주소는 절대 주소로 바꿔 Jellyfin/ffmpeg 가 방송사 CDN 에서 직접 받게 한다)
  GET /ch/<id>.aac|.mp3  HLS 가 아닌 스트림: 새 주소로 302
  GET /status            채널별 점검 결과(JSON)
  GET /health            핵심 채널(KBS·MBC·SBS 주소 발급, EBS)이 정상이면 200, 아니면 503

KBS·MBC·SBS·CPBC 는 접속마다 유효기간이 있는 토큰 주소를 주므로 고정 M3U 로는 금방 끊긴다 → 여기서 매번 새로 받는다.
환경변수: RADIO_BASE(목록에 쓸 이 서버 주소), RADIO_REGIONS(all | main | 지역명 쉼표), RADIO_CHECK_SEC(점검 주기)
"""
import concurrent.futures, datetime, http.server, json, os, re, sys, threading, time, urllib.parse, urllib.request

HERE = os.path.dirname(os.path.abspath(__file__))
CATALOG = json.load(open(os.path.join(HERE, 'stations.json'), encoding='utf-8'))['stations']
BY_ID = {s['id']: s for s in CATALOG}
BASE = os.environ.get('RADIO_BASE', 'http://radio-proxy:8098').rstrip('/')
REGIONS = os.environ.get('RADIO_REGIONS', 'all')
CHECK_SEC = int(os.environ.get('RADIO_CHECK_SEC', '3600'))
PORT = int(os.environ.get('RADIO_PORT', '8098'))
UA = 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36'
CORE = ['kbs-1r', 'kbs-1fm', 'mbc-sfm', 'mbc-fm4u', 'sbs-power', 'ebs-fm']   # /health 판단 기준
URL_TTL = 300                                                                # 발급 주소 재사용 시간(초)

_cache, _lock = {}, threading.Lock()       # id → (만료시각, url)
STATE = {}                                 # id → {ok, format, error, checked}
LAST_CHECK = {'at': None}


def log(*a):
    print(datetime.datetime.now().strftime('%F %T'), *a, flush=True)


def get(url, timeout=10, limit=None):
    req = urllib.request.Request(url, headers={'User-Agent': UA, 'Accept': '*/*'})
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.geturl(), (r.headers.get_content_type() or ''), (r.read(limit) if limit else r.read())


def _text(url):
    return get(url)[2].decode('utf-8', 'replace').strip()


def bsmbc_code():
    """부산MBC: 한국시간 오늘 YYMMDD 를 숫자→알파벳 표로 바꾼 '날짜코드'가 주소에 들어간다."""
    m = dict(zip('0123456789', 'qhsagbjcpd'))
    d = datetime.datetime.now(datetime.timezone(datetime.timedelta(hours=9))).strftime('%y%m%d')
    return ''.join(m[c] for c in d)


def resolve_fresh(s):
    k = s['kind']
    if k == 'static':
        return s['url']
    if k == 'kbs':
        j = json.loads(_text('https://cfpwwwapi.kbs.co.kr/api/v1/landing/live/channel_code/' + s['code']))
        items = j.get('channel_item') or []
        item = next((i for i in items if i.get('media_type') == 'radio'), items[0] if items else {})
        return item.get('service_url')
    if k == 'mbc':
        u = _text('https://sminiplay.imbc.com/aacplay.ashx?agent=webapp&channel=' + s['channel'])
        return u if u.startswith('http') else None
    if k == 'sbs':
        u = _text('https://apis.sbs.co.kr/play-api/1.0/livestream/%s?protocol=hls&ssl=Y' % s['path'])
        return u if u.startswith('http') else None
    if k == 'cpbc':
        try:
            j = json.loads(_text('https://apis.cpbc.co.kr/play-api/2.0/onair/channel/radio'))
            u = j['onair']['source']['mediasource']['mediaurl']
            if u:
                return u
        except Exception as e:
            log('cpbc api 실패 → 고정 주소', e)
        return s['fallback']
    if k == 'bsmbc':
        return 'https://brook.bsmbc.com/live/%s.%s/playlist.m3u8' % (s['prefix'], bsmbc_code())
    if k == 'afn':
        xml = _text('https://playerservices.streamtheworld.com/api/livestream?station=%s&transports=http%%2Chls&version=1.10' % s['station'])
        ips = re.findall(r'<ip>(.*?)</ip>', xml)
        return 'https://%s/%sAAC.aac' % (ips[-1] if ips else s['default_host'], s['station'])
    raise ValueError('unknown kind ' + k)


def resolve(sid, fresh=False):
    s = BY_ID[sid]
    now = time.time()
    with _lock:
        hit = _cache.get(sid)
    if hit and hit[0] > now and not fresh and s['kind'] != 'static':
        return hit[1]
    u = resolve_fresh(s)
    if not u:
        raise RuntimeError('주소 발급 실패')
    with _lock:
        _cache[sid] = (now + URL_TTL, u)
    return u


def absolutize(playlist, base):
    """m3u8 안의 상대 URI(세그먼트·변형 재생목록·키)를 base 기준 절대 주소로."""
    out = []
    for line in playlist.splitlines():
        if line and not line.startswith('#'):
            line = urllib.parse.urljoin(base, line.strip())
        elif 'URI="' in line:
            line = re.sub(r'URI="([^"]+)"', lambda m: 'URI="%s"' % urllib.parse.urljoin(base, m.group(1)), line)
        out.append(line)
    return '\n'.join(out) + '\n'


def is_hls(url, ctype, head):
    return head.lstrip().startswith(b'#EXTM3U') or 'mpegurl' in ctype or url.split('?')[0].endswith('.m3u8')


def check_one(s):
    st = {'checked': datetime.datetime.now().isoformat(timespec='seconds')}
    try:
        u = resolve(s['id'], fresh=True)
        final, ctype, head = get(u, timeout=10, limit=65536)
        if is_hls(final, ctype, head):
            st['format'] = 'hls'
            text = head.decode('utf-8', 'replace')
            if '#EXT-X-STREAM-INF' in text:                       # 마스터 → 첫 변형 재생목록 확인
                var = next(l for l in text.splitlines() if l and not l.startswith('#'))
                final2, _, head2 = get(urllib.parse.urljoin(final, var.strip()), timeout=10, limit=65536)
                text = head2.decode('utf-8', 'replace')
            if '#EXTINF' not in text:
                raise RuntimeError('세그먼트 없음')
        else:
            st['format'] = 'stream'
            if len(head) < 4096:
                raise RuntimeError('데이터 부족(%dB, %s)' % (len(head), ctype))
        st['ok'] = True
    except Exception as e:
        st['ok'] = False
        st['error'] = ('%s: %s' % (type(e).__name__, e))[:200]
    return s['id'], st


def check_all():
    with concurrent.futures.ThreadPoolExecutor(12) as ex:
        for sid, st in ex.map(check_one, CATALOG):
            prev = STATE.get(sid, {})
            if 'format' not in st and 'format' in prev:
                st['format'] = prev['format']
            STATE[sid] = st
    LAST_CHECK['at'] = datetime.datetime.now().isoformat(timespec='seconds')
    bad = [k for k, v in STATE.items() if not v['ok']]
    log('점검 완료: 정상 %d / 전체 %d, 실패 %s' % (len(STATE) - len(bad), len(STATE), ','.join(bad) or '-'))


def checker():
    while True:
        try:
            check_all()
        except Exception as e:
            log('점검 오류', e)
        time.sleep(CHECK_SEC)


def wanted(s):
    if REGIONS == 'all':
        return True
    regions = {r.strip() for r in REGIONS.split(',')}
    return s['region'] in regions


def playlist():
    lines = ['#EXTM3U']
    main_no, reg_no = 1, 101
    for s in CATALOG:
        if not wanted(s):
            continue
        st = STATE.get(s['id'])
        if st is not None and not st['ok']:
            continue                                   # 최근 점검 실패 → 목록에서 뺀다 (다음 점검에서 돌아오면 다시 포함)
        if s['region'] == 'main':
            no, main_no = main_no, main_no + 1
        else:
            no, reg_no = reg_no, reg_no + 1
        fmt = (st or {}).get('format') or ('stream' if s['kind'] == 'afn' or 'm3u8' not in s.get('url', 'm3u8') else 'hls')
        ext = 'm3u8' if fmt == 'hls' else 'aac'
        name = s['name'].replace(',', ' ')
        lines.append('#EXTINF:-1 tvg-id="%s" tvg-name="%s" tvg-chno="%d" group-title="%s",%s' % (s['id'], name, no, s['group'], name))
        lines.append('%s/ch/%s.%s' % (BASE, s['id'], ext))
    return '\n'.join(lines) + '\n'


class H(http.server.BaseHTTPRequestHandler):
    server_version = 'radio-proxy/1'

    def send(self, code, body, ctype='text/plain; charset=utf-8', extra=None):
        b = body.encode('utf-8') if isinstance(body, str) else body
        self.send_response(code)
        self.send_header('Content-Type', ctype)
        self.send_header('Content-Length', str(len(b)))
        self.send_header('Cache-Control', 'no-store')
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
        if self.command != 'HEAD':
            self.wfile.write(b)

    def do_HEAD(self):
        self.do_GET()

    def do_GET(self):
        p = urllib.parse.urlparse(self.path).path
        try:
            if p in ('/playlist.m3u', '/playlist.m3u8'):
                return self.send(200, playlist(), 'audio/x-mpegurl; charset=utf-8')
            if p == '/status':
                return self.send(200, json.dumps({'last_check': LAST_CHECK['at'], 'stations': STATE}, ensure_ascii=False, indent=1),
                                 'application/json; charset=utf-8')
            if p == '/health':
                bad = [c for c in CORE if not STATE.get(c, {}).get('ok')]
                ok = LAST_CHECK['at'] is not None and not bad
                return self.send(200 if ok else 503, json.dumps({'ok': ok, 'last_check': LAST_CHECK['at'], 'core_failed': bad,
                                 'total': len(STATE), 'healthy': sum(1 for v in STATE.values() if v['ok'])}, ensure_ascii=False),
                                 'application/json; charset=utf-8')
            m = re.fullmatch(r'/ch/([\w-]+)\.(m3u8|aac|mp3)', p)
            if not m or m.group(1) not in BY_ID:
                return self.send(404, 'not found')
            sid = m.group(1)
            u = resolve(sid)
            if m.group(2) != 'm3u8':
                return self.send(302, '', extra={'Location': u})
            try:
                final, ctype, body = get(u, timeout=10)
            except Exception:
                final, ctype, body = get(resolve(sid, fresh=True), timeout=10)   # 토큰 만료 등 → 새로 받아 1회 재시도
            if not body.lstrip().startswith(b'#EXTM3U'):
                return self.send(302, '', extra={'Location': final})
            return self.send(200, absolutize(body.decode('utf-8', 'replace'), final), 'application/vnd.apple.mpegurl')
        except Exception as e:
            log('요청 실패', p, type(e).__name__, e)
            return self.send(502, 'upstream error: %s' % type(e).__name__)

    def log_message(self, fmt, *args):
        if os.environ.get('RADIO_ACCESS_LOG'):
            log(self.address_string(), fmt % args)


if __name__ == '__main__':
    if len(sys.argv) > 1 and sys.argv[1] == 'check':              # 1회 점검만: python radio_proxy.py check
        check_all()
        for sid, st in STATE.items():
            if not st['ok']:
                print('FAIL', sid, BY_ID[sid]['name'], st.get('error'))
        sys.exit(0)
    threading.Thread(target=checker, daemon=True).start()
    log('radio-proxy :%d 채널 %d개, regions=%s, base=%s' % (PORT, len(CATALOG), REGIONS, BASE))
    http.server.ThreadingHTTPServer(('0.0.0.0', PORT), H).serve_forever()
