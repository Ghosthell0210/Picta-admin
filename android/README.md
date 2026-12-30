# Picta Studio APK (Android Nativo - Kotlin + Jetpack Compose)

Aplicación Android nativa (`minSdk 26` / Android 8.0+) conectada directamente a la API de Picta (`https://api.picta.cu`) y subida directa a MinIO (`https://s3.picta.cu`), sin depender de la web ni navegador.

## Compilación automática en GitHub Actions

1. Sube este repositorio a GitHub.
2. Entra a la pestaña **Actions** y ejecuta el workflow **Build Picta Admin Studio APK** (también corre automáticamente en cada `push` a `main`/`master`).
3. Descarga el artefacto `picta-admin-studio-debug-apk` listo para instalar en Android 8.0+.

### Firma opcional para APK Release
Si deseas firmar el APK `release` desde GitHub Actions, configura estos Secrets en **Settings → Secrets and variables → Actions**:
- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`
