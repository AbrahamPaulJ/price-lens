**Real payments work in Solflare.** Solflare blocked every Price Lens payment as "Scam site detected" because the app named its server's workers.dev address to wallets. Price Lens now introduces itself to wallets with its GitHub page, and a real SOL payment went through on a Galaxy S25 Ultra on Dec 12 2026, approved in Solflare: https://solscan.io/tx/5aJLarA8P5e21CYZqdSoCuLk86vRpTps9bvKkbdZ4yPBLriWyjoi3HUgQqHqCf4d2wpQ6RVGNdB7j9YXLr4b9ntk

- The same day a devnet USDC payment went through Fake Wallet (1.5 test USDC, memo "Order 43"): https://solscan.io/tx/7T9wyMo7sNByJB5dSJpNsxXqa5BNUe3KX6DoCaFxa26YusMzay6YLnsXGKtUtjA1mc6na8N6SGjBuYxiuaiVi1m?cluster=devnet
- Wallets that check asset links now show Price Lens as unverified (github.com does not serve them); a domain of our own would fix that.
- Phantom (an email-login account, version 26.45.0) received the payment request but never showed its approval sheet, so nothing was sent. Use Solflare or Fake Wallet.
- The home screen's buttons wrap onto a second row instead of squeezing "Ask to be paid" into a narrow column.
- After updating, connect your wallet again (the app's name for wallets changed, so the old connection no longer matches).

Android 8 or newer, arm64 (Seeker and other recent phones). Installs over v1.3.0 and earlier (same signing key). Server: https://price-lens.longtail-apps.workers.dev
