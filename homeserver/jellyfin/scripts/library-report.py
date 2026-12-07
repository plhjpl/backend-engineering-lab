#!/usr/bin/env python3
"""NAS 라이브러리 인식 점검 리포트 (WSL). 스캔이 끝난 뒤 실행.

  python3 -I scripts/library-report.py [--out 파일.md]

- 영화: 메타데이터 미매칭(TMDB/IMDb ID 없음), 한 항목에 여러 파일이 묶인 경우
- TV: 미매칭 시리즈, 시리즈별 에피소드 수 vs 하드링크 트리의 파일 수
- 음악: 아티스트·앨범 태그가 없는 곡 수
API 키는 D:\\Docker\\jellyfin\\.env 에서 읽고 출력하지 않는다. 호출은 컨테이너 안 curl 로.
"""
import collections, json, subprocess, sys, urllib.parse

ENVF = '/mnt/d/Docker/jellyfin/.env'


def key():
    for line in open(ENVF, encoding='utf-8-sig'):
        if line.startswith('JELLYFIN_API_KEY='):
            return line.split('=', 1)[1].strip()
    sys.exit('JELLYFIN_API_KEY 없음')


K = key()


def api(path):
    out = subprocess.run(['docker', 'exec', '-e', 'K=' + K, 'jellyfin', 'sh', '-c',
                          'curl -fsS -H "Authorization: MediaBrowser Token=\\"$K\\"" "http://localhost:8096$0"', path],
                         capture_output=True, text=True, check=True).stdout
    return json.loads(out)


def items(params):
    q = urllib.parse.urlencode(dict(Recursive='true', Limit='100000', **params))
    return api('/Items?' + q)['Items']


def lib_id(name):
    return next(f['ItemId'] for f in api('/Library/VirtualFolders') if f['Name'] == name)


def tree_counts():
    """컨테이너 안 /media/nas/tv/<쇼> 별 동영상 파일 수"""
    sh = r'cd /media/nas/tv && for d in */; do printf "%s\t%s\n" "${d%/}" "$(find "$d" -type f \( -iname "*.mkv" -o -iname "*.mp4" -o -iname "*.avi" -o -iname "*.ts" -o -iname "*.wmv" -o -iname "*.m4v" \) | wc -l)"; done'
    out = subprocess.run(['docker', 'exec', 'jellyfin', 'sh', '-c', sh], capture_output=True, text=True, check=True).stdout
    return {l.split('\t')[0]: int(l.split('\t')[1]) for l in out.splitlines() if '\t' in l}


def main():
    lines = []
    p = lines.append
    mv = items({'ParentId': lib_id('NAS 영화'), 'IncludeItemTypes': 'Movie', 'Fields': 'ProviderIds,Path,MediaSources'})
    unmatched = [m for m in mv if not (m.get('ProviderIds') or {}).get('Tmdb') and not (m.get('ProviderIds') or {}).get('Imdb')]
    multi = [m for m in mv if len(m.get('MediaSources') or []) > 1]
    p('## 영화 — %d개, 미매칭 %d, 여러 파일 묶임 %d' % (len(mv), len(unmatched), len(multi)))
    for m in sorted(unmatched, key=lambda x: x['Name']):
        p('- 미매칭: %s  (`%s`)' % (m['Name'], m.get('Path', '').replace('/media/nas/movies/', '')))
    for m in multi:
        p('- 묶임 %d개: %s' % (len(m['MediaSources']), m['Name']))
    tv = lib_id('NAS TV')
    series = items({'ParentId': tv, 'IncludeItemTypes': 'Series', 'Fields': 'ProviderIds,Path'})
    eps = items({'ParentId': tv, 'IncludeItemTypes': 'Episode', 'Fields': 'Path'})
    by = collections.Counter(e.get('SeriesName') for e in eps)
    tc = tree_counts()
    s_unm = [s for s in series if not (s.get('ProviderIds') or {}).get('Tmdb') and not (s.get('ProviderIds') or {}).get('Tvdb')]
    p('\n## TV — 시리즈 %d, 에피소드 %d (트리 파일 %d), 미매칭 시리즈 %d' % (len(series), len(eps), sum(tc.values()), len(s_unm)))
    for s in sorted(series, key=lambda x: x['Name']):
        folder = s.get('Path', '').rsplit('/', 1)[-1]
        n, t = by.get(s['Name'], 0), tc.get(folder, 0)
        if n != t:
            p('- 에피소드 수 차이: %s — Jellyfin %d / 파일 %d' % (s['Name'], n, t))
    p('- 미매칭 시리즈: ' + (', '.join(sorted(s['Name'] for s in s_unm)) or '없음'))
    songs = items({'ParentId': lib_id('NAS 음악'), 'IncludeItemTypes': 'Audio', 'Fields': 'Path'})
    no_artist = [s for s in songs if not s.get('Artists')]
    no_album = [s for s in songs if not s.get('Album')]
    p('\n## 음악 — 곡 %d, 아티스트 태그 없음 %d, 앨범 태그 없음 %d' % (len(songs), len(no_artist), len(no_album)))
    text = '\n'.join(lines) + '\n'
    if '--out' in sys.argv:
        open(sys.argv[sys.argv.index('--out') + 1], 'w', encoding='utf-8').write(text)
    print(text)


if __name__ == '__main__':
    main()
