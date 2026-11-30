# Sürüm bildirimi

Sürüm yayınlandıktan sonra güncelleme bildirimi doğrudan Firebase Cloud Messaging üzerinden `releases` konusuna gönderilir. GitHub Actions üzerinden bildirim gönderilmez.

Bildirim verileri `type=update`, sürüm numarası ve değişiklik notlarını içerir. Bildirimi göndermeden önce yayın ve APK doğrulanır; aynı bildirim tekrarlanmaz.
