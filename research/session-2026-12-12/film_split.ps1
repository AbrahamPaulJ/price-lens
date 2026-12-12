# Films 1.4.0's new scenes in one take (rec.py runs separately): A$45 typed, the worth screen's new CoinGecko lines,
# split the bill 3 ways, and the devnet friend wallet (friend.mjs, on the PC) paying shares 2 and 3 while the app ticks them off.
$here = 'C:\Users\abrah\Desktop\CC\competitions\coingecko-longtail\tracks\mobile\research\session-2026-12-12'
$s = 'C:\Users\abrah\AppData\Local\Temp\claude\s\370426459881\scratchpad'
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"; $d = '192.168.0.29:5555'
Set-Location $here
function Mark($t) { "{0:HH:mm:ss.f} {1}" -f (Get-Date), $t }
function Link() {
  & $adb -s $d shell screencap -p /sdcard/Movies/pl-peek.png | Out-Null
  & $adb -s $d pull /sdcard/Movies/pl-peek.png "$s\peek.png" 2>$null | Out-Null
  & $adb -s $d shell rm /sdcard/Movies/pl-peek.png | Out-Null
  python -c "import cv2; print(cv2.QRCodeDetector().detectAndDecode(cv2.imread(r'$s\peek.png'))[0])"
}
Start-Sleep 2
Mark "type"; python tap.py "Type" | Out-Null; Start-Sleep 1; & $adb -s $d shell input text 45; Start-Sleep 1; python tap.py "Show" | Out-Null
Start-Sleep 7; Mark "worth shown"
& $adb -s $d shell input swipe 540 1700 540 1100 900; Start-Sleep 4
& $adb -s $d shell input swipe 540 1900 540 600 900; Start-Sleep 3
& $adb -s $d shell input swipe 540 1900 540 600 900; Start-Sleep 2
Mark "split"; python tap.py "Split the bill" | Out-Null; Start-Sleep 3
& $adb -s $d shell input tap 951 880; Start-Sleep 3
python tap.py "Make the codes" | Out-Null; Start-Sleep 4; Mark "codes made"
$l = Link; Mark "pay share 2: $l"; node friend.mjs pay "$l"; Mark "share 2 sent"
Start-Sleep 9
python tap.py "3" | Out-Null; Start-Sleep 3
$l = Link; Mark "pay share 3: $l"; node friend.mjs pay "$l"; Mark "share 3 sent"
Start-Sleep 10; Mark "end"
python tap.py --list | Select-Object -First 12
