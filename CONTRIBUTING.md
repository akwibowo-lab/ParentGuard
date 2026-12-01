# Contributing

[Bahasa Indonesia](#berkontribusi)

Bug reports and pull requests are welcome.

**Before you start**
- For a larger change, open an issue first so we can agree on the approach.
- Security problems go through private vulnerability reporting, not public issues. See [SECURITY.md](SECURITY.md).

**Scope.** ParentGuard stays visible to the child. Pull requests that hide the app, read message content, log keystrokes, or record the screen, camera, or microphone will be closed.

**Checks to run**

```bash
# backend
cd backend && php artisan test

# child app and parent app
cd android && ./gradlew testDebugUnitTest lintDebug
cd android-parent && ./gradlew testDebugUnitTest lintDebug
```

**Commits.** Use [Conventional Commits](https://www.conventionalcommits.org/) (`feat(android): ...`, `fix(backend): ...`). Keep each pull request to one topic.

**Never commit** `.env`, `google-services.json`, `firebase-service-account.json`, keystores, or tokens.

---

## Berkontribusi

Laporan bug dan pull request dipersilakan.

**Sebelum mulai**
- Untuk perubahan besar, buka issue dulu agar pendekatannya bisa disepakati.
- Masalah keamanan dilaporkan lewat private vulnerability reporting, bukan issue publik. Lihat [SECURITY.id.md](SECURITY.id.md).

**Cakupan.** ParentGuard tetap terlihat oleh anak. Pull request yang menyembunyikan aplikasi, membaca isi pesan, merekam ketikan, atau merekam layar, kamera, atau mikrofon akan ditutup.

**Pemeriksaan yang perlu dijalankan**

```bash
# backend
cd backend && php artisan test

# aplikasi anak dan aplikasi orang tua
cd android && ./gradlew testDebugUnitTest lintDebug
cd android-parent && ./gradlew testDebugUnitTest lintDebug
```

**Commit.** Gunakan [Conventional Commits](https://www.conventionalcommits.org/) (`feat(android): ...`, `fix(backend): ...`). Satu pull request untuk satu topik.

**Jangan pernah commit** `.env`, `google-services.json`, `firebase-service-account.json`, keystore, atau token.
