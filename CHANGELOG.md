# Changelog

## 1.0.9 - 2026-12-06

- Android: Add a dedicated settings page for server URL, encrypted 7bu Token, photo retention, and appearance. Keep the pairing code, camera, and gallery actions on the home screen.
- Android: Add Day, Night, and Follow system modes, with the system mode as the default. Preserve existing saved configuration and camera destinations across activity recreation.
- Android: Use the system document picker for gallery images without extra photo-read permissions. Keep legacy storage access limited to Android 9 and earlier for camera output.
- Add Android regression coverage for API 26, 28, and 35, plus native layout previews. Rewrite the project README with theme previews, setup guidance, architecture, and build instructions.
- Align release components and documentation at 1.0.9.

## 1.0.8 - 2026-12-06

- Android and macOS: Add a locally saved relay server URL with HTTP/HTTPS validation and trailing-slash cleanup. Android uploads use the configured URL; saving the macOS setting cancels the old connection and creates a new pairing session.
- macOS: Remove the `PC` menu bar status icon. Keep the receiver accessible from the Dock and application menu, including pairing-code refresh, hosted-link copy (Command-L), and quit.
- Include the download website in the source repository and regenerate Android/macOS packages, source archives, API documentation, and SHA256SUMS.txt for 1.0.8.
