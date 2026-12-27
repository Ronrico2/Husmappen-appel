# Husmappen

Husets mappe på din telefon. Dokumenter, garantier, manualer, faste værdier (fx indregulering af gulvvarme) og vedligeholdelse samlet ét sted.

- Alt gemmes lokalt på telefonen. Ingen konto, ingen sky, intet abonnement, ingen reklamer.
- Android (minimum Android 9) og iPhone (iOS 15), skrevet i Kotlin med Compose Multiplatform og Material 3. Se `IOS.md` for iPhone-versionen.

## Hvad kan den

| | |
|---|---|
| **Mappe** | Tre slags poster: *Dokument* (forsikring, skøde, tilladelser), *Udstyr* (garanti, købsdato, model, manual) og *Faste værdier* (nøgle og værdi, fx kreds 1 = 1,2 l/min). Søg i alt på tværs af titel, noter, værdier og bilagsnavne. Filtrér på type og rum. |
| **Bilag** | Vedhæft PDF'er og billeder, eller tag et foto direkte. Del en PDF eller et billede fra en anden app til Husmappen, så åbner en ny post med bilaget. |
| **Opgaver** | Tilbagevendende vedligeholdelse (hver måned, kvartal, halvår, år eller to år) med næste frist. Tryk på cirklen for at markere udført; næste frist beregnes automatisk. Fortryd i bunden. 13 foreslåede opgaver til et almindeligt hus. |
| **Overblik** | Forsiden viser det, der er over tid eller udløber inden for 30 til 60 dage. |
| **Påmindelser** | En notifikation omkring kl. 8, når noget forfalder om 7 dage, 1 dag eller i dag. Garantier og dokumenter varsles 30 og 7 dage før. Forfaldne ting nævnes om mandagen. |
| **Rum** | Egen rumliste, der kan omdøbes og udvides. |
| **Sikkerhedskopi** | Hele mappen som én ZIP-fil (data og bilag). Gendan på en ny telefon. |
| **PDF-rapport** | Alle poster og værdier sorteret efter rum, plus vedligeholdelsesplan. Til forsikring, salg eller håndværkere. |
| **Udseende** | Lyst, mørkt eller systemets tema. Valgfrit Material You (telefonens farver) på Android 12 og nyere. |

## Sådan bygger du APK'en

### Med GitHub Actions (som GLM Måler)

1. Opret et nyt privat repository på GitHub.
2. Upload hele indholdet af denne mappe, også den skjulte mappe `.github`.
3. Gå til **Actions**, vælg **Byg APK** og tryk **Run workflow** (den starter også selv ved hver upload til `main`).
4. Når den er grøn, åbn kørslen og hent **Husmappen-debug-apk** under *Artifacts*.
5. Pak zip-filen ud og installér `app-debug.apk` på telefonen.

### Med Android Studio

Åbn mappen, lad Gradle synkronisere, vælg `androidApp`, og tryk Run. Kræver Android Studio Ladybug eller nyere og JDK 17.

## Hvor ligger data

- `data.json` og mappen `attachments` i appens private lager. Andre apps kan ikke læse dem.
- Skrivning sker atomisk (først en midlertidig fil, så en omdøbning), og en ødelagt datafil bliver omdøbt i stedet for at blive slettet.
- Appen sender kun data ud af telefonen, når du selv slår det til:
  - **Automatisk sikkerhedskopi på mail** (Mere → Automatisk sikkerhedskopi). Kræver internettilladelse. Appen sender ZIP-filen direkte fra din egen mailkonto (SMTP) efter den tidsplan du vælger. Adgangskoden (en app-adgangskode) gemmes krypteret med Android Keystore og ligger ikke i data.json eller i sikkerhedskopien.
  - **Synkronisering mellem telefoner** (Mere → Synkroniser med anden telefon). Går direkte over Bluetooth, uden internet. Den der lytter skal sige ja. Tema, mailindstillinger og adgangskode deles ikke.
- Synkroniseringen fletter efter id og ændringstid (nyeste ændring vinder). Poster og opgaver der er ens (samme titel og rum) bliver slået sammen til én. Sletninger huskes i 180 dage, så de følger med til den anden telefon.

## Opbygning

```
app/src/main/java/dk/husmappen/
  core/     Ren Kotlin uden Android: datamodel, JSON, datoer, søgning, opgavelogik, forslag
  data/     Store (lagring og bilag), Backup (ZIP), Report (PDF)
  notify/   Daglig påmindelse med WorkManager
  ui/       Compose-skærme og designsystem
core-test/  Enhedstest af core (91 kontroller)
```

Testen af `core` kan køres med en Kotlin-compiler:

```
kotlinc app/src/main/java/dk/husmappen/core/*.kt core-test/CoreTest.kt -include-runtime -d core.jar
java -cp core.jar CoreTestKt
```

## Sprog

Ved første start vælger man sprog (alle 24 EU-sprog + engelsk USA). Sproget kan skiftes senere under Mere → Udseende → Sprog. Oversættelserne ligger som `app/src/main/assets/i18n/<kode>.json` (dansk tekst → oversættelse). Mangler en nøgle, vises den danske tekst.
