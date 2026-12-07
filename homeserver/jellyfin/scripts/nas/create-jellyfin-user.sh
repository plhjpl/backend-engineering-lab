#!/bin/sh
# Synology DSM 7 에서 sudo 로 실행: Jellyfin 전용 계정 생성(또는 비밀번호 갱신) + 공유폴더 읽기 전용 권한.
#   sudo sh ~/jellyfin-nas/create-jellyfin-user.sh [계정=jellyfin] [공유폴더=video]
# 비밀번호는 PC 쪽 nas-video.sh prepare 가 올려 둔 ~/.jellyfin_smb_pw(600)에서 읽고, 끝나면 지운다.
# 계정이 이미 있고 비밀번호 파일이 없으면 비밀번호는 그대로 두고 공유폴더 권한만 준다 (예: music 추가).
# 비밀번호를 화면·로그에 출력하지 않는다.
set -eu
U="${1:-jellyfin}"
SHARE="${2:-video}"
[ "$(id -u)" = 0 ] || { echo "sudo 로 실행하세요"; exit 1; }
OWNER="${SUDO_USER:-}"
[ -n "$OWNER" ] || { echo "SUDO_USER 없음: sudo 로 실행하세요"; exit 1; }
OWNER_HOME=$(awk -F: -v u="$OWNER" '$1==u{print $6}' /etc/passwd)
PW_FILE="$OWNER_HOME/.jellyfin_smb_pw"
PW=""
[ -s "$PW_FILE" ] && PW=$(head -n1 "$PW_FILE" | tr -d '\r\n')
SHARE_PATH=$(/usr/syno/sbin/synoshare --get "$SHARE" | sed -n 's/^[[:space:]]*Path[^[]*\[\(.*\)\].*/\1/p' | head -n1)
[ -n "$SHARE_PATH" ] || SHARE_PATH=$(ls -d /volume*/"$SHARE" 2>/dev/null | head -n1)
[ -d "$SHARE_PATH" ] || { echo "공유폴더 경로를 찾지 못함: $SHARE"; exit 1; }

# 1) 계정: 있으면 비밀번호만 갱신, 없으면 생성 (전체 이름, 만료 없음, 메일 없음)
if /usr/syno/sbin/synouser --get "$U" >/dev/null 2>&1; then
  if [ -n "$PW" ]; then
    /usr/syno/sbin/synouser --setpw "$U" "$PW" >/dev/null
    echo "[1] 계정 $U 존재 → 비밀번호 갱신"
  else
    echo "[1] 계정 $U 존재 → 비밀번호 유지 (권한만 추가)"
  fi
else
  [ -n "$PW" ] || { echo "비밀번호 파일 없음: $PW_FILE (PC에서 nas-video.sh prepare 먼저)"; exit 1; }
  /usr/syno/sbin/synouser --add "$U" "$PW" "Jellyfin media reader" 0 "" 0 >/dev/null
  echo "[1] 계정 $U 생성"
fi

# 2) 공유폴더 읽기 전용 (DSM 공유 권한). ACL 공유폴더라 ACL 에도 RO 항목이 들어갔는지 확인
/usr/syno/sbin/synoshare --setuser "$SHARE" RO + "$U" >/dev/null
if ! /usr/syno/bin/synoacltool -get "$SHARE_PATH" | grep -q "user:$U:allow"; then
  # r-x---a-R-c-- = 읽기·실행·속성/확장속성/권한 읽기 (쓰기·삭제 없음), 하위 상속 fd
  /usr/syno/bin/synoacltool -add "$SHARE_PATH" "user:$U:allow:r-x---a-R-c--:fd--" >/dev/null
fi
echo "[2] $SHARE ($SHARE_PATH) ACL:"
/usr/syno/bin/synoacltool -get "$SHARE_PATH" | grep "user:$U:" || { echo "ACL 확인 실패"; exit 1; }

# 3) 비밀번호 파일 삭제
rm -f "$PW_FILE"
echo "[3] 비밀번호 파일 정리. 완료 — PC 에서 nas-video.sh test 로 SMB 마운트를 확인하세요."
