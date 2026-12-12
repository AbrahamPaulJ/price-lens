# Card A up to the wallet's approval sheet, fast (Solflare). Never approves: prints the sheet so the session can check it first.
Set-Location 'C:\Users\abrah\Desktop\CC\competitions\coingecko-longtail\tracks\mobile\research\session-2026-12-12'
python send.py A | Out-Null
Start-Sleep 6
python tap.py "Pay 0.0035 SOL"
Start-Sleep 2
python tap.py "Solflare"
Start-Sleep 1
python tap.py "Just once" 2>$null
Start-Sleep 3
python tap.py "Skip for now"
Start-Sleep 3
python tap.py --list | Select-Object -First 14
