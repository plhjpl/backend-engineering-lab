#!/usr/bin/env python3
"""Audiobookshelf 초기 설정 (멱등). WSL 에서: python3 -I scripts/setup.py [--env D:/Docker/audiobookshelf/.env 경로]

1) /healthcheck 대기  2) 첫 실행이면 root 계정 생성(.env 의 ABS_ROOT_USER/ABS_ROOT_PASS)
3) 로그인 → "팟캐스트" 라이브러리(/podcasts, podcast, iTunes 검색 지역 kr) 없으면 생성
4) 서버 언어 한국어. 비밀번호·토큰은 출력하지 않는다.
"""
import json, os, sys, time, urllib.error, urllib.request

BASE = os.environ.get('ABS_URL', 'http://127.0.0.1:13378')
ENVF = sys.argv[sys.argv.index('--env') + 1] if '--env' in sys.argv else '/mnt/d/Docker/audiobookshelf/.env'
LIB_NAME, LIB_PATH = '팟캐스트', '/podcasts'


def env():
    d = {}
    for line in open(ENVF, encoding='utf-8-sig'):
        line = line.strip()
        if line and not line.startswith('#') and '=' in line:
            k, v = line.split('=', 1)
            d[k.strip()] = v.strip()
    return d


def call(method, path, body=None, token=None):
    req = urllib.request.Request(BASE + path, method=method, data=None if body is None else json.dumps(body).encode(),
                                 headers={'Content-Type': 'application/json', 'x-return-tokens': 'true',
                                          **({'Authorization': 'Bearer ' + token} if token else {})})
    with urllib.request.urlopen(req, timeout=15) as r:
        t = r.read().decode()
        return json.loads(t) if t.strip().startswith(('{', '[')) else t


def main():
    e = env()
    user, pw = e.get('ABS_ROOT_USER', 'root'), e.get('ABS_ROOT_PASS')
    if not pw:
        sys.exit('.env 에 ABS_ROOT_PASS 가 없습니다')
    for _ in range(60):
        try:
            if call('GET', '/healthcheck') is not None:
                break
        except Exception:
            time.sleep(3)
    st = call('GET', '/status')
    if not st.get('isInit'):
        call('POST', '/init', {'newRoot': {'username': user, 'password': pw}})
        print('[1] root 계정 생성:', user)
    else:
        print('[1] 이미 초기화됨')
    try:
        u = call('POST', '/login', {'username': user, 'password': pw})['user']
    except urllib.error.HTTPError as ex:
        sys.exit('로그인 실패(%s) — 웹에서 비밀번호를 바꿨다면 .env 의 ABS_ROOT_PASS 도 맞추세요' % ex.code)
    tok = u.get('accessToken') or u.get('token')
    libs = call('GET', '/api/libraries', token=tok)
    libs = libs.get('libraries', libs) if isinstance(libs, dict) else libs
    if any(l['name'] == LIB_NAME for l in libs):
        print('[2] 라이브러리 이미 있음:', LIB_NAME)
    else:
        call('POST', '/api/libraries', {'name': LIB_NAME, 'folders': [{'fullPath': LIB_PATH}], 'icon': 'podcast',
                                        'mediaType': 'podcast', 'provider': 'itunes',
                                        'settings': {'podcastSearchRegion': 'kr'}}, token=tok)
        print('[2] 라이브러리 생성:', LIB_NAME, LIB_PATH)
    try:
        call('PATCH', '/api/settings', {'language': 'ko'}, token=tok)
        print('[3] 서버 언어 ko')
    except urllib.error.HTTPError as ex:
        print('[3] 언어 설정 건너뜀(%s)' % ex.code)
    libs = call('GET', '/api/libraries', token=tok)
    libs = libs.get('libraries', libs) if isinstance(libs, dict) else libs
    print('라이브러리:', [(l['name'], l['mediaType'], [f['fullPath'] for f in l['folders']]) for l in libs])
    print('버전:', call('GET', '/status').get('serverVersion'))


if __name__ == '__main__':
    main()
