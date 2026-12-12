# Opens card A, taps Pay, picks Phantom fast, then screenshots every 3 s for 18 s. Never taps anything inside Phantom.
$here = 'C:\Users\abrah\Desktop\CC\competitions\coingecko-longtail\tracks\mobile\research\session-2026-12-12'
$s = 'C:\Users\abrah\AppData\Local\Temp\claude\s\370426459881\scratchpad'
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"; $d = '192.168.0.29:5555'
Set-Location $here
python send.py A | Out-Null
Start-Sleep 4
python tap.py "Pay 0.0035 SOL"
Start-Sleep 1
python tap.py "Phantom"
for ($i = 1; $i -le 6; $i++) {
  Start-Sleep 3
  & $adb -s $d shell screencap -p /sdcard/Movies/pl-peek.png | Out-Null
  & $adb -s $d pull /sdcard/Movies/pl-peek.png "$s\try$i.png" 2>$null | Out-Null
  ffmpeg -v error -y -i "$s\try$i.png" -vf scale=360:-1 "$s\try${i}s.png"
  $top = & $adb -s $d shell dumpsys activity activities | Select-String 'topResumedActivity'
  "t=$($i*3)s $top"
}
& $adb -s $d shell rm /sdcard/Movies/pl-peek.png | Out-Null
