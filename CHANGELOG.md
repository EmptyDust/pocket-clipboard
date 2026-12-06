# Changelog

## 1.0.8 - 2026-12-06

- Android and macOS: Add a locally saved relay server URL with HTTP/HTTPS validation and trailing-slash cleanup. Android uploads use the configured URL; saving the macOS setting cancels the old connection and creates a new pairing session.
- macOS: Remove the `PC` menu bar status icon. Keep the receiver accessible from the Dock and application menu, including pairing-code refresh, hosted-link copy (Command-L), and quit.
- Include the download website in the source repository and regenerate Android/macOS packages, source archives, API documentation, and SHA256SUMS.txt for 1.0.8.
