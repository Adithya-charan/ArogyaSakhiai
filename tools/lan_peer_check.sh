#!/usr/bin/env bash
# Checks the ASHA-ANM sync over a real Wi-Fi network between one Android phone (the ASHA, listening) and this computer
# (the ANM, connecting): encrypted referral, seen/reviewed replies, duplicate reply, a dropped connection and recovery,
# an unknown device and a revoked device. Uses synthetic data, an in-memory database and throw-away keys.
#
#   usage: bash tools/lan_peer_check.sh <adb serial> <phone Wi-Fi IP>
#
# Needs the debug app and its test APK on the phone, built with -PidSuffix=.lan, and the phone on the same Wi-Fi.
set -u
export MSYS_NO_PATHCONV=1
S=${1:?adb serial}; HOST=${2:?phone Wi-Fi IP}; PORT=8991
ADB=${ADB:-E:/Android/Sdk/platform-tools/adb.exe}
PKG=com.hc05.companion.lan
cd "$(dirname "$0")/.."
WORK=$(mktemp -d); trap 'rm -rf "$WORK"' EXIT
openssl ecparam -name prime256v1 -genkey -noout -out "$WORK/ec.pem" 2>/dev/null
openssl pkcs8 -topk8 -nocrypt -in "$WORK/ec.pem" -outform DER -out "$WORK/key.der"
openssl ec -in "$WORK/ec.pem" -pubout -outform DER -out "$WORK/pub.der" 2>/dev/null
PUB_HEX=$(od -An -tx1 -v "$WORK/pub.der" | tr -d ' \n')

"$ADB" -s "$S" shell "am force-stop $PKG; run-as $PKG rm -f files/lan_peer.txt"
"$ADB" -s "$S" shell "am instrument -w -r -e class com.hc05.companion.LanPeerServerTest -e peerPub $PUB_HEX -e port $PORT $PKG.test/androidx.test.runner.AndroidJUnitRunner" > "$WORK/phone.log" 2>&1 &
SERVER=$!
PHONE_PUB=""
for _ in $(seq 40); do
  PHONE_PUB=$("$ADB" -s "$S" shell "run-as $PKG cat files/lan_peer.txt" 2>/dev/null | tr -d '\r\n')
  [[ "$PHONE_PUB" =~ ^[0-9a-f]+$ ]] && break
  kill -0 $SERVER 2>/dev/null || { echo "the phone test ended before it was listening:"; cat "$WORK/phone.log"; exit 1; }
  sleep 1
done
[[ "$PHONE_PUB" =~ ^[0-9a-f]+$ ]] || { echo "the phone never started listening"; cat "$WORK/phone.log"; kill $SERVER 2>/dev/null; exit 1; }
echo "phone is listening on $HOST:$PORT, starting the computer side"

HC_LAN_HOST=$HOST HC_LAN_PORT=$PORT HC_LAN_PHONE_PUB=$PHONE_PUB HC_LAN_KEY=$(cygpath -m "$WORK/key.der" 2>/dev/null || echo "$WORK/key.der") HC_LAN_PUB=$(cygpath -m "$WORK/pub.der" 2>/dev/null || echo "$WORK/pub.der") \
  ./gradlew :app:testDebugUnitTest --tests '*LanPeerClientTest*' --rerun --offline --max-workers=2 > "$WORK/pc.log" 2>&1
PC=$?
[ $PC -ne 0 ] && { echo "computer side failed:"; grep -E "Exception|Error|FAILED|at com.hc05" "$WORK/pc.log" | head -25; "$ADB" -s "$S" shell "am force-stop $PKG"; }
wait $SERVER
tr -d '\r' < "$WORK/phone.log" | grep -E "LAN |OK \(|FAILURES|Exception|AssertionError" | sed 's/^INSTRUMENTATION_STATUS: stream=//'
if [ $PC -eq 0 ] && grep -q "OK (1 test)" "$WORK/phone.log"; then echo "LAN PEER CHECK: PASS"; else echo "LAN PEER CHECK: FAIL"; exit 1; fi
