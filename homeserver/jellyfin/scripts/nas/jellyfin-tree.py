#!/usr/bin/env python3
# Synology video 공유폴더 → Jellyfin 용 하드링크 트리 (원본은 이동·이름변경하지 않음).
#
#   <ROOT>/.jellyfin/movies/       영화 (원래 폴더 구조 유지, 맨 위 낱개 파일은 <이름>/ 폴더로 감쌈)
#   <ROOT>/.jellyfin/tv/<쇼>/...   TV (SxxEyy 는 Season 폴더 + 원래 이름, 국내 방송은 "<쇼> S01E<n> <날짜> - 부제")
#   <ROOT>/.jellyfin/musicvideos/  뮤직비디오 모음 폴더
#
# 같은 btrfs 공유폴더 안의 하드링크라 용량이 늘지 않는다. 원본을 지우면(휴지통 포함) 다음 실행 때 링크를 정리한다.
# 점(.)으로 시작하는 폴더라 Plex·DSM 색인은 보지 않는다. 트리 안의 파일은 모두 이 스크립트가 만든 링크다.
# NAS 의 Python 3.8 에서 동작해야 한다 (외부 모듈 없음).
#
#   python3 jellyfin-tree.py [--root /volume1/video] [--apply]     기본은 dry-run(요약만)
#   python3 jellyfin-tree.py --list videos.tsv --plan plan.tsv     오프라인 분류 미리보기 (PC 에서)
import argparse, collections, os, re, sys

VIDEO = {'.mkv', '.mp4', '.avi', '.ts', '.wmv', '.m4v', '.mov', '.mpg', '.mpeg', '.flv', '.webm'}
SUBS = {'.srt', '.smi', '.ass', '.ssa', '.sub', '.idx', '.vtt', '.sup'}
SKIP_DIRS = {'@eaDir', '#recycle', '#snapshot', '.jellyfin'}
TREE = '.jellyfin'

QUALITY = re.compile(r'[. _-](?:2160|1080|720|576|480|360)[pP]\b.*$')
SXE = re.compile(r'^(?P<show>.*?)[. _-]*[Ss](?P<s>\d{1,2})[. _-]?[Ee](?P<e>\d{1,3})(?!\d)')
# 국내 방송: "쇼.E365.180510.부제.720p-NEXT" / "쇼.180510.부제.720p-NEXT" / "쇼.E01.181111.720p-NEXT"
KOR = re.compile(r'^(?P<show>.+?)\.(?:E(?P<e>\d{1,4})\.)?(?P<d>\d{6})(?:\.(?P<title>.+?))?$')
KOR_TD = re.compile(r'^(?P<show>.+?)\.E(?P<e>\d{1,4})\.(?P<title>.+?)\.(?P<d>\d{6})$')   # 부제 뒤에 날짜
KOR_EP = re.compile(r'^(?P<show>.+?)\.E(?P<e>\d{1,4})(?:\.(?P<title>.+?))?$')     # 날짜 없이 회차만
TAG = re.compile(r'^\s*\[[^\]]{1,20}\]\s*')
SAMPLE = re.compile(r'(?i)(^|[ ._-])sample([ ._-]?\d*)?$')
MV_DIR = re.compile(r'(?i)뮤비|뮤직비디오|music ?video|\bMV\b')
TRAIL_NUM = re.compile(r'^(?P<pre>.*?)[ ._-]*(?:EP?|第)?(?P<n>\d{1,3})(?:集|화|회)?$', re.I)


def clean_show(s):
    s = TAG.sub('', s)
    if ' ' not in s.strip() and '.' in s:
        s = s.replace('.', ' ')
    s = re.sub(r'\s+', ' ', s).strip(' .-_')
    m = re.match(r'^(.*?)\s*\(?((?:19|20)\d{2})\)?$', s)     # "The Flash 2014" → "The Flash (2014)"
    if m and m.group(1):
        s = '%s (%s)' % (m.group(1), m.group(2))
    return s.replace('/', '_') or 'Unknown'


def ymd(d):
    yy, mm, dd = int(d[:2]), d[2:4], d[4:6]
    return '%d-%s-%s' % (2000 + yy if yy < 70 else 1900 + yy, mm, dd)


def classify(rel, folder_info):
    """rel: 공유폴더 기준 상대경로. 반환 (kind, show, target_rel)
    kind: movies|tv|musicvideos|skip. tv 의 target_rel 은 '{show}' 자리표시자를 쓴다(쇼 이름 통일 후 채움)."""
    d, base = os.path.split(rel)
    stem, ext = os.path.splitext(base)
    if SAMPLE.search(stem):
        return 'skip', None, None
    top = rel.split('/')[0]
    if d and MV_DIR.search(d):
        return 'musicvideos', None, rel
    m = SXE.match(stem)
    if m:
        show = clean_show(m.group('show')) if m.group('show').strip(' ._-') else clean_show(os.path.basename(d) or top)
        return 'tv', show, '{show}/Season %02d/%s' % (int(m.group('s')), base)
    q = QUALITY.sub('', stem)
    m = KOR_TD.match(q) or KOR.match(q)
    if not (m and re.match(r'^\d{2}(0[1-9]|1[0-2])(0[1-9]|[12]\d|3[01])$', m.group('d'))):
        m = KOR_EP.match(q)
    if m:
        name = ''
        if m.group('e'):
            name += ' S01E%02d' % int(m.group('e'))
        if 'd' in m.groupdict() and m.group('d'):
            name += ' ' + ymd(m.group('d'))
        if m.group('title'):
            name += ' - ' + m.group('title').strip()
        return 'tv', clean_show(m.group('show')), '{show}/{show}%s%s' % (name.replace('/', '_'), ext)
    if d and folder_info.get(d):                      # 번호만 붙은 시리즈 폴더
        n = TRAIL_NUM.match(stem)
        return 'tv', folder_info[d], '{show}/{show} S01E%02d%s' % (int(n.group('n')), ext)
    if not d:                                         # 맨 위 낱개 영화 → 자기 이름 폴더
        return 'movies', None, '%s/%s' % (stem, base)
    return 'movies', None, rel


def series_folders(videos):
    """동영상 5개 이상, 80% 이상이 '<같은 접두어> <번호>' 인 폴더 → 쇼 이름"""
    by = collections.defaultdict(list)
    for r in videos:
        if '/' in r:
            by[os.path.dirname(r)].append(os.path.splitext(os.path.basename(r))[0])
    out = {}
    for d, stems in by.items():
        if len(stems) < 5 or MV_DIR.search(d):
            continue
        pres = [TRAIL_NUM.match(s).group('pre').strip() if TRAIL_NUM.match(s) else None for s in stems]
        if any(SXE.match(s) or KOR.match(QUALITY.sub('', s)) for s in stems):
            continue
        cnt = collections.Counter(pres)
        pre, k = cnt.most_common(1)[0]
        if pre is not None and k >= 0.8 * len(stems):
            name = os.path.basename(d)
            name = re.split(r'(?i)[. ](?:EP?\d+[-~]|S\d{2}\b|(?:19|20)\d{2}\b|\d{3,4}p\b)', name)[0]
            out[d] = clean_show(name or pre)
    return out


def plan(videos, sidecars):
    """videos: 상대경로 목록, sidecars: dir → [자막 파일명]. 반환 [(kind, target_rel, source_rel)]"""
    fi = series_folders(videos)
    cls = [(rel,) + classify(rel, fi) for rel in sorted(videos)]
    # 띄어쓰기·대소문자만 다른 쇼 이름은 하나로 (가장 많이 쓰인 표기)
    var = collections.defaultdict(collections.Counter)
    for _, k, show, _ in cls:
        if k == 'tv':
            var[re.sub(r'\s+', '', show).lower()][show] += 1
    canon = {sh: c.most_common(1)[0][0] for c in var.values() for sh in c}
    items, seen = [], set()
    for rel, kind, show, tgt in cls:
        if kind == 'skip':
            continue
        if kind == 'tv':
            tgt = tgt.replace('{show}', canon[show])
        t = '%s/%s' % (kind, tgt)
        root, ext = os.path.splitext(t)
        i = 2
        while t in seen:                              # 같은 회차가 채널 태그만 다르게 두 번 있는 경우
            t = '%s [%d]%s' % (root, i, ext); i += 1
        seen.add(t)
        items.append((kind, t, rel))
        d, base = os.path.split(rel)
        stem = os.path.splitext(base)[0]
        tstem = os.path.splitext(t)[0]
        for sub in sidecars.get(d, []):               # 자막: "<영상이름>.ko.srt" 등 → 링크 이름도 맞춘다
            if sub.startswith(stem + '.') or os.path.splitext(sub)[0] == stem:
                st = tstem + sub[len(stem):]
                if st not in seen:
                    seen.add(st); items.append((kind, st, os.path.join(d, sub)))
    return items


def scan(root):
    videos, sidecars = [], collections.defaultdict(list)
    for dp, dns, fns in os.walk(root):
        dns[:] = [x for x in dns if x not in SKIP_DIRS and not x.startswith('.')]
        rd = os.path.relpath(dp, root)
        rd = '' if rd == '.' else rd
        for f in fns:
            if f.startswith('.'):
                continue
            e = os.path.splitext(f)[1].lower()
            if e in VIDEO:
                videos.append(os.path.join(rd, f))
            elif e in SUBS:
                sidecars[rd].append(f)
    return videos, sidecars


def apply(root, items, do):
    tree = os.path.join(root, TREE)
    want = {os.path.join(tree, t): os.path.join(root, s) for _, t, s in items}
    st = collections.Counter()
    if do:
        os.makedirs(tree, exist_ok=True)
    dev = os.stat(root).st_dev
    for dst, src in want.items():
        try:
            s = os.stat(src)
        except FileNotFoundError:
            continue
        if s.st_dev != dev:
            st['other_fs'] += 1; continue
        try:
            if os.stat(dst).st_ino == s.st_ino:
                st['ok'] += 1; continue
            st['relink'] += 1
            if do: os.unlink(dst)
        except FileNotFoundError:
            st['new'] += 1
        if do:
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            os.link(src, dst)
    if os.path.isdir(tree):                            # 원하지 않는 링크(원본 삭제·분류 변경) 정리
        for dp, dns, fns in os.walk(tree, topdown=False):
            for f in fns:
                p = os.path.join(dp, f)
                if p not in want:
                    st['removed'] += 1
                    if do: os.unlink(p)
            if do and dp != tree and not os.listdir(dp):
                os.rmdir(dp)
    return st


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--root', default='/volume1/video')
    ap.add_argument('--apply', action='store_true')
    ap.add_argument('--list', help='오프라인: "크기<TAB>상대경로" 목록 파일')
    ap.add_argument('--plan', help='계획을 TSV 로 저장 (kind, target, source)')
    a = ap.parse_args()
    if a.list:
        videos = [l.rstrip('\n').split('\t', 1)[1] for l in open(a.list, encoding='utf-8', errors='replace') if '\t' in l]
        sidecars = {}
    else:
        videos, sidecars = scan(a.root)
    items = plan(videos, sidecars)
    c = collections.Counter(k for k, _, s in items if os.path.splitext(s)[1].lower() in VIDEO)
    shows = len({t.split('/')[1] for k, t, _ in items if k == 'tv'})
    print('동영상 %d → 영화 %d, TV %d (쇼 %d), 뮤직비디오 %d, 제외 %d, 자막 링크 %d' % (
        len(videos), c['movies'], c['tv'], shows, c['musicvideos'], len(videos) - sum(c.values()),
        len(items) - sum(c.values())))
    if a.plan:
        with open(a.plan, 'w', encoding='utf-8') as f:
            for k, t, s in items:
                f.write('%s\t%s\t%s\n' % (k, t, s))
    if not a.list:
        st = apply(a.root, items, a.apply)
        print(('적용' if a.apply else 'dry-run') + ': ' + ', '.join('%s %d' % kv for kv in sorted(st.items())))


if __name__ == '__main__':
    main()
