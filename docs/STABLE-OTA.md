# Stable updates from 0.9.9

Install the signed release once. The stable app (com.pooyan.namakadetv.tv) is separate from preview builds. Back up profiles before switching. Each new MainActivity checks GitHub Releases in the background. The stable channel caches the newest eligible APK and checks its SHA-256, package, version name, increasing code and signing certificates. The owner can defer installation. Android may require install permission and confirmation.

For each future build increase versionCode above 64 and versionName above 0.9.9. Build with ./gradlew assembleRelease and no signing environment variables. Sign the aligned unsigned APK on a trusted machine with the ORIGINAL private key outside this repository. Example for version 1.0.0 with Android build tools on PATH and private files outside the source tree

    apksigner sign --ks /secure/Pooyan-TV-OTA.p12 --ks-key-alias pooyan --out Pooyan-TV-v1.0.0-premium-stable.apk app/build/outputs/apk/release/app-release-unsigned.apk
    apksigner verify --verbose --print-certs Pooyan-TV-v1.0.0-premium-stable.apk

Compare certificate SHA-256 with 0.9.9. Publish the APK in PooyanGhorbani/Pooyan-TV as a regular GitHub release tagged v1.0.0. Verify that the Releases API includes its sha256 digest. Drafts, pre-releases and Actions artifacts cannot trigger stable updates. Keep the key and password private and backed up separately.
