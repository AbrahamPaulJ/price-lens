# Cards C, D, E in real SOL mode: open each, hold it on screen, print what it says, close. Never taps Pay.
Set-Location 'C:\Users\abrah\Desktop\CC\competitions\coingecko-longtail\tracks\mobile\research\session-2026-12-12'
foreach ($c in 'C', 'D', 'E') {
  python send.py $c | Out-Null
  Start-Sleep 9
  "--- card $c"
  python tap.py --list | Select-Object -First 8
  Start-Sleep 3
  python tap.py "Close sheet" | Out-Null
  Start-Sleep 3
}
