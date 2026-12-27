# Husmappen på iPhone

Appen er nu delt i tre dele:

| Mappe | Hvad |
|---|---|
| `shared/` | Al fælles kode (Kotlin + Compose Multiplatform): datamodel, logik, alle skærme, neon-design, sprog. Platformsforskelle ligger i `androidMain/` og `iosMain/`. |
| `androidApp/` | Selve Android-appen (manifest, ikon, `MainActivity`). |
| `iosApp/` | Den lille iPhone-skal (SwiftUI) og `project.yml`, som XcodeGen laver et Xcode-projekt ud fra. |

## Hvad virker på iPhone i denne version

Mappe, opgaver, rum, forslag, overblik med diagram, neon- og lyst tema, 24 sprog, bilag (filer og kamera), deling, sikkerhedskopi som ZIP (kan gendannes på tværs af Android og iPhone), PDF-rapport og påmindelser kl. 8 (lagt 45 dage frem, hver gang du åbner appen eller gemmer noget).

Findes ikke på iPhone endnu: automatisk sikkerhedskopi på mail og Bluetooth-synkronisering. De rækker er skjult i Mere. Dele-til-Husmappen fra andre apps (share extension) er heller ikke med endnu.

## Bygge med GitHub Actions

1. Tryk **Actions → Byg iPhone-app → Run workflow**.
2. Jobbet *simulator* bygger uden signering og viser, om koden kan oversættes.
3. Jobbet *ipa* kører først, når du har lagt signeringsnøglerne ind (herunder).

## Signering med betalt Apple Developer-konto

Gør det én gang:

1. På developer.apple.com → **Identifiers**: opret et App ID med bundle id `dk.husmappen` (eller skift id i `iosApp/project.yml`).
2. **Certificates**: opret et *Apple Distribution*-certifikat (kræver en CSR fra Nøglering på en Mac, eller `openssl`) og eksportér det som `.p12` med en adgangskode.
3. **Profiles**: opret en provisioning profile til App ID'et.
   - *App Store* hvis appen skal på TestFlight (anbefalet, holder i 90 dage pr. build).
   - *Ad Hoc* hvis den kun skal på dine egne registrerede telefoner (så sæt `IOS_EXPORT_METHOD` til `ad-hoc`).
4. På GitHub → repo → **Settings → Secrets and variables → Actions**, opret:

| Secret | Indhold |
|---|---|
| `IOS_CERTIFICATE_P12_BASE64` | `.p12`-filen som base64 (`base64 -i cert.p12`) |
| `IOS_CERTIFICATE_PASSWORD` | adgangskoden til `.p12` |
| `IOS_PROVISIONING_PROFILE_BASE64` | `.mobileprovision` som base64 |
| `IOS_TEAM_ID` | dit Team ID (10 tegn) |
| `IOS_EXPORT_METHOD` | valgfri: `app-store` (standard), `ad-hoc` eller `development` |
| `APP_STORE_CONNECT_KEY_ID`, `APP_STORE_CONNECT_ISSUER_ID`, `APP_STORE_CONNECT_KEY_P8_BASE64` | valgfri: en App Store Connect API-nøgle. Hvis de er sat, sendes `.ipa` automatisk til TestFlight. |

Når nøglerne er der, giver hver kørsel en `.ipa` under *Artifacts*.
