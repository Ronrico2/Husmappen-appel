# Husmappen på iPhone

Appen er nu delt i tre dele:

| Mappe | Hvad |
|---|---|
| `shared/` | Al fælles kode (Kotlin + Compose Multiplatform): datamodel, logik, alle skærme, neon-design, sprog. Platformsforskelle ligger i `androidMain/` og `iosMain/`. |
| `androidApp/` | Selve Android-appen (manifest, ikon, `MainActivity`). |
| `iosApp/` | Den lille iPhone-skal (SwiftUI) og `project.yml`, som XcodeGen laver et Xcode-projekt ud fra. |

## Hvad virker på iPhone i denne version

Mappe, opgaver, rum, flere huse, forslag, overblik med diagram, neon- og lyst tema, 24 sprog, bilag (filer og kamera), deling, sikkerhedskopi som ZIP (kan gendannes på tværs af Android og iPhone), sikkerhedskopi på mail, PDF-rapport og påmindelser kl. 8.

Findes ikke på iPhone endnu: Bluetooth-synkronisering (den række er skjult i Mere) og at dele ind i Husmappen fra andre apps (share extension).

## Bygge med GitHub Actions

1. Tryk **Actions → Byg iPhone-app → Run workflow**.
2. Jobbet *simulator* bygger uden signering og viser, om koden kan oversættes.
3. Jobbet *ipa* kører først, når de fire secrets herunder er lagt ind. Det bygger en signeret `.ipa`, gemmer den under *Artifacts* og sender den til TestFlight.

## Signering (ingen Mac nødvendig)

Signeringen klares af Apple med en App Store Connect API-nøgle ("cloud signing"). Du skal altså ikke lave certifikater eller provisioning profiles selv.

Det skal du have på plads hos Apple (trin for trin i vejledningen "Kom i gang med Apple"):

1. Betalt Apple Developer-konto og dit **Team ID**.
2. Et **App ID** med bundle id `dk.husmappen` (eller skift id i `iosApp/project.yml`).
3. En **app** i App Store Connect med samme bundle id.
4. En **API-nøgle** med rollen *Admin*.

På GitHub → repo → **Settings → Secrets and variables → Actions** opretter du:

| Secret | Indhold |
|---|---|
| `APP_STORE_CONNECT_KEY_ID` | Key ID på API-nøglen |
| `APP_STORE_CONNECT_ISSUER_ID` | Issuer ID (står øverst på nøgle-siden) |
| `APP_STORE_CONNECT_KEY_P8` | hele indholdet af `.p8`-filen, også linjerne med BEGIN og END (base64 af filen virker også) |
| `IOS_TEAM_ID` | dit Team ID (10 tegn) |

Buildnummeret sættes automatisk til GitHub-kørslens nummer, så hver upload til TestFlight er gyldig.
