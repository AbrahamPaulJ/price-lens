$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"; $d = '192.168.0.29:5555'
$s = 'C:\Users\abrah\AppData\Local\Temp\claude\s\370426459881\scratchpad'
& $adb -s $d shell screencap -p /sdcard/Movies/pl-peek.png | Out-Null
& $adb -s $d pull /sdcard/Movies/pl-peek.png "$s\peek.png" | Out-Null
& $adb -s $d shell rm /sdcard/Movies/pl-peek.png | Out-Null
ffmpeg -v error -y -i "$s\peek.png" -vf scale=540:-1 "$s\peek_s.png"
& $adb -s $d shell dumpsys activity activities | Select-String 'topResumedActivity'
