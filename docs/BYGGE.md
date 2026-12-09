# Bygga Tandem

> All kompilering, lint och alla tester körs i GitHub Actions eller på en utvecklardator,
> aldrig på en server som kör tjänster.

## Lokalt (utvecklardator)

Krav: JDK 21 (t.ex. Temurin 21) och Android SDK med plattform 37 (Android Studio installerar
den; AGP laddar annars ner en saknad plattform om licenserna är godkända). Ange SDK:n med
`ANDROID_HOME` eller `local.properties` (`sdk.dir=...`, checkas aldrig in).

```sh
./gradlew :app:assembleSideloadDebug     # debug-APK: app/build/outputs/apk/sideload/debug/
./gradlew ciLint ciTest                  # samma kontroller som CI
./gradlew :feature:onboarding:testDebugUnitTest   # en enskild modul
```

Debug-bygget har paketnamnet `casa.moller.tandem.dev` och versionsnamnet `<version>-dev`
(t.ex. `0.1.0-dev`), så det
kan installeras bredvid release-bygget.

## Versioner

- Alla beroenden och plugins: `gradle/libs.versions.toml` (verifierade 2026-10-09).
- Gradle 9.7.1 via wrappern (med `distributionSha256Sum`). Kör alltid `./gradlew`.
- AGP 9.5.0 med **inbyggd Kotlin** (Kotlin 2.4.21). Pluginen `org.jetbrains.kotlin.android`
  används inte. Rotens `build.gradle.kts` deklarerar alla plugins med `apply false`, vilket
  lyfter AGP:s inbyggda Kotlin från 2.2.10 (och KSP från 2.2.10-2.0.2) till katalogens version –
  ta inte bort raderna. CI kontrollerar versionen med `buildEnvironment`. KSP ≥ 2.3.6 och
  Hilt ≥ 2.59.2 krävs av AGP 9; Hilts kotlin-metadata-jvm måste kunna läsa Kotlin 2.4.
- KSP stannar på 2.3.12 (Renovate #6 föreslog 2.3.13 tillsammans med AGP 9.5.0): 2.3.13 tappar
  biblioteksymboler när flera KSP-uppgifter kör samtidigt i samma daemon (`org.gradle.parallel`),
  och då faller hela Hilt-moduler bort utan fel i KSP-steget (`[Dagger/MissingBinding]` i
  `hiltJavaCompile…`, google/ksp#3286). Rättat i 2.3.14 (2026-11-13); `renovate.json` hoppar över
  2.3.13, så Renovate föreslår 2.3.14 när den är 14 dagar gammal.
- AGP 9.5 registrerar `generate<Variant>ComposePreviewRunfiles` för varje variant med Compose
  (underlag för Compose-förhandsvisningar). Uppgiften går bara att skapa för en variant som har
  enhetstester, och med AGP 9:s standard (`android.onlyEnableUnitTestForTheTestedBuildType`) har
  bara debug det, inte release eller minified. Ingen flagga stänger av den (bara
  `buildFeatures.compose`), men den skapas först när något ber om den. Ett beroende på
  `tasks.matching { … }` skapar alla uppgifter i projektet och stoppade därför `ciTest` och
  `updateRoborazziGoldens` ("Unit tests are disabled for this variant"); `tasks.named { … }` gör
  likadant när den används som beroende (prövat i CI). `AndroidRoborazziConventionPlugin` väljer
  därför Roborazzi-uppgifterna som **namn** ur `tasks.names` (`existingTaskNames`), som inte
  skapar någon uppgift. Låt aldrig en uppgiftssamling vara beroende i build-logic, och slå inte på
  enhetstester för release för att komma runt felet.
- Sätt inte `android.builtInKotlin`, `android.newDsl`, `android.disallowKotlinSourceSets` eller
  `android.enableJetifier` i `gradle.properties`.
- Bytekod: Java 17. CI kör på JDK 21 (krävs av Robolectric för SDK 36+).
- targetSdk 37 (Android 17) sedan Fas 5 (bana sdk37), Wear OS-appen targetSdk 36
  (`wearTargetSdk` i katalogen); se "Target SDK 37". Robolectric kör enhetstesterna på SDK 36
  (`config/robolectric/robolectric.properties`); Android 17-tester väljer 37 med `@Config`.
- compileSdk 37 är ett krav (Compose 1.12, core 1.19, material3 1.5 och Navigation 3 kräver det).
  Förhandsbiblioteken är material3 1.5.0-beta02 (Expressive), inkapslat i `core:designsystem`, och
  `androidx.appfunctions` 1.0.0-beta01 (Fas 5, bara i `:app`, se "App Functions").
- DataStore 1.3.0 (2026-10-21, Renovate #5). `datastore-tink` är stabil sedan 1.3.0 men används
  inte: `AeadSerializer` vill ha en färdig `Aead` och gör varje dekrypteringsfel till en
  `CorruptionException`, så ett Keystore som inte svarar just nu och en förlorad nyckel ser
  likadana ut. `core:datastore` behåller sin egen serialiserare (`EncryptedDocumentSerializer`).
  1.3.0 lägger serialiserarens `CorruptionException` inuti en egen ("Corruption in file …",
  `FileStorage`), så orsaken (`UnreadableDocumentException`) är inte längre den direkta `cause` i
  undantaget som felhanteraren får. Kontosparet letar därför längs hela orsakskedjan
  (`unreadableReason()`); utan det blev en oanvändbar nyckel "kontona går inte att läsa" i stället
  för `KEY_UNUSABLE` (`EncryptedAccountStoreTest.unusableKeyIsResetAndFlagged`). Beteendet är
  detsamma som på 1.2.1: nycklarna nollställs, sparet töms och återställningen flaggas.

## Byggvarianter

- Build types: `debug` (`.dev`, `-dev`) och `release` (R8 + resurskrympning,
  `app/proguard-rules.pro` plus modulernas `consumer-rules.pro`). Release-signering läggs till av
  release-flödet och läses bara från miljövariabler/CI-secrets.
- `minified` (`.minified`, `-minified`, bara för `sideload`): `initWith(release)`, alltså exakt
  samma R8-konfiguration som release (full mode, samma regelfiler, resurskrympning), men signerad
  med den publika debug-nyckeln och med en egen nätverkskonfiguration som också litar på
  röktestets test-CA. Används bara av release-röktestet nedan; installeras bredvid den riktiga
  appen och kan aldrig ersätta den.
- Flavor-dimension `distribution`: `sideload` (Obtainium/GitHub Releases) och `play`. Ingen
  F-Droid-flavor (beslut B10, 2026-10-10). CI bygger och testar `sideloadDebug`.

## Moduler

| Modul | Typ | Får bero på |
|---|---|---|
| `:app` | applikation | allt den kopplar ihop |
| `:feature:onboarding`, `:feature:recipes`, `:feature:home`, `:feature:cook`, `:feature:shopping`, `:feature:mealplan` (Fas 2), `:feature:pantry`, `:feature:scan` (Fas S) | `tandem.android.feature` | `core:{data,domain,ui,designsystem,model,common}` – aldrig `core:network`/`core:database`/`core:sync`/`core:datastore`/`core:timer`/`core:ai` (tillåtelselista, `checkModuleGraph` regel 1) och aldrig en annan feature (timers nås via `TimerController` i `core:data`, se "Fas 1b – kontrakt") |
| `:feature:shell` | `tandem.android.feature` | som ovan **plus** `feature:recipes`, `feature:home`, `feature:cook`, `feature:shopping`, `feature:mealplan`, `feature:pantry` och `feature:scan`: skalet är navigationsvärden (se Navigering) |
| `:feature:widgets` (Fas 3) | `tandem.android.feature` + Glance | hemskärmswidgets, snabbinställningsrutan och genvägarna; läser `core:data` genom en Hilt-entry point och öppnar appen med `core:ui` `AppOpenIntents` (se "Widgets, snabbinställning och genvägar") |
| `:core:ai` (Fas S) | Android-bibliotek + Hilt | `core:{data,model,datastore,common}`, aldrig `core:network`/`sync`/`database` (`checkModuleGraph` regel 5); foto av kylen (se "Fas S – kontrakt") |
| `:core:data` | Android-bibliotek + Hilt | `core:{network,datastore,model,common}`; repository-gränssnitten för Fas 1 |
| `:core:database` | Android-bibliotek + Hilt + `tandem.android.room` | `core:{model,common}` |
| `:core:sync` | Android-bibliotek + Hilt + WorkManager/hilt-work | `core:{data,network,database,datastore,domain,model,common}` |
| `:core:testing` | Android-bibliotek, **bara för tester** | `core:{data,model}`; fakes, exempeldata, fixturer |
| `:core:timer` | Android-bibliotek + Hilt + serialization (Fas 1b) | `core:{data,domain,model,common}` (använder `data` och `model`); implementerar `TimerController`, se "Timers" |
| `:core:network` | Android-bibliotek + Hilt + serialization | `core:{common,model}` |
| `:core:datastore` | Android-bibliotek + Hilt + serialization | `core:{common,model}` |
| `:core:designsystem` | Android-bibliotek + Compose | – |
| `:core:ui` | Android-bibliotek + Compose | `core:{designsystem,model}` |
| `:core:model`, `:core:common`, `:core:domain` | ren Kotlin/JVM | `domain` → `model`, `common` |
| `:contract-tests` | ren Kotlin/JVM | – (pratar HTTP med en tillfällig Tandoor) |
| `:smoke` | `tandem.android.test` (test-APK) | – (svart låda: rör bara `:app`s minifierade APK via skärmen) |
| `:wear` (Fas 5) | `tandem.android.application` + Compose för Wear OS, **ingen Hilt** | bara `core:{model,common,domain,network,watchlink}` (`checkModuleGraph` regel 6); Wear OS-appen, se "Klockan" |
| `:core:watch` (Fas 5) | Android-bibliotek + Hilt | `core:{data,network,datastore,model,common,watchlink}`; telefonens sida av klockan (`WatchRepository`, Data Layer), se "Klockan" |
| `:core:watchlink` (Fas 5) | ren Kotlin/JVM + serialization | –; protokollet mellan telefon och klocka |

Alla moduler för Fas 1a, 1b, 2 och S finns redan i `settings.gradle.kts`. Nya beroenden läggs i modulens egen
`build.gradle.kts`; använd typsäkra projektreferenser (`projects.core.model`) och katalogen
(`libs.…`).

## Convention plugins (`build-logic/convention`)

| Plugin-id | Gör |
|---|---|
| `tandem.android.application` | `com.android.application`, compileSdk/minSdk/targetSdk från katalogen, Java 17, lint- och testinställningar |
| `tandem.android.library` | `com.android.library` med samma inställningar. Namespace blir automatiskt `casa.moller.tandem.<modulsökväg>` (`:core:network` → `casa.moller.tandem.core.network`). Registrerar `ciTest` (`testDebugUnitTest`) och `ciLint` (ktlint + `lintDebug`) |
| `tandem.android.compose` | Compose-kompilatorn, Compose BOM, `compose-ui`-bundeln (material3 1.5.0-beta02), tooling, Compose UI-test och Roborazzi-bibliotek för tester |
| `tandem.android.hilt` | KSP + Hilt (`hilt-android`, `ksp(hilt-compiler)`), ingen kapt |
| `tandem.android.feature` | library + compose + hilt, plus `core:{data,domain,ui,designsystem,model,common}`, `hilt-lifecycle-viewmodel-compose`, lifecycle-compose och Navigation 3 |
| `tandem.android.test` | `com.android.test` (test-APK mot en annan moduls APK: `:smoke`, `:benchmark`) med samma SDK-nivåer och Java 17, ktlint. Registrerar `ciLint` (ktlint + detekt) |
| `tandem.jvm.library` | `org.jetbrains.kotlin.jvm`, Java 17, JUnit 5 (Jupiter) + Turbine + coroutines-test. Registrerar `ciTest` (`test`) och `ciLint` (ktlint) |
| `tandem.android.room` | KSP + Room 3 (`androidx.room3`): runtime, paging, `ksp(room3-compiler)`, room3-testing för tester. Schemat exporteras till `<modul>/schemas/` (se Room) |
| `tandem.module-graph` | Uppgiften `checkModuleGraph` (modulgrafens regler, se nedan). Läggs på automatiskt av application-, library- och JVM-pluginerna; `ciLint` beror på den |
| `tandem.detekt` | detekt 2.0 (light mode) med Compose-reglerna, `config/detekt/detekt.yml` och `<modul>/detekt-baseline.xml`. Läggs på automatiskt av application-, library-, JVM- och test-pluginerna; `ciLint` beror på `detekt` (se "Fas 1b – CI") |

Alla moduler får **ktlint** (`org.jlleitschuh.gradle.ktlint`, motorn ktlint 1.8.0, plan §5.6).
Reglerna står i `.editorconfig` i roten: stilen `android_studio`, högst 140 tecken per rad, och
`@Composable`-funktioner får heta med stor bokstav. `ciLint` kör `ktlintCheck`; `./gradlew
ktlintFormat` rättar det som går att rätta automatiskt.

### Modulgrafen (`checkModuleGraph`)

Plan §5.2:s beroenderegler kontrolleras i varje modul av `checkModuleGraph` (en del av `ciLint`,
alltså av `pr.yml`). Den läser de projektberoenden modulen själv deklarerar och fallerar om:

1. en `:feature:*` beror på någon annan `:core:*` än `:core:{data,domain,ui,designsystem,model,common}`
   – en tillåtelselista, så `:core:network`, `:core:database`, `:core:sync`, `:core:datastore`,
   `:core:timer`, `:core:ai` och framtida implementationsmoduler stoppas utan att reglerna ändras
   (features pratar bara med `:core:data`; `:core:testing` styrs av regel 4),
2. en `:feature:*` beror på en annan `:feature:*` – utom `:feature:shell`, som är navigationsvärd,
3. en `:core:*` beror på en `:feature:*`,
4. något annat än en testkonfiguration (`testImplementation` m.fl.) beror på `:core:testing`,
5. `:core:ai` beror på `:core:network`, `:core:sync` eller `:core:database` (Fas S: AI-anropen har
   egna HTTP-klienter, så ingen Tandoor-interceptor, header, token eller cookie kan nå dem).
6. `:wear` (Fas 5) beror på något annat än `:core:{model,common,domain,network,watchlink}` (en
   tillåtelselista: aldrig telefonens data, synk, lagring, timrar, UI, AI eller features; `:core:testing`
   bara i tester).

Reglerna står i `build-logic/convention/src/main/kotlin/casa/moller/tandem/buildlogic/ModuleGraph.kt`.
Reglernas egna tester (`ModuleGraphRulesTest`, bl.a. att `:feature:*` aldrig når `:core:timer` eller `:core:ai` i
någon konfiguration, inte heller i tester) körs i `pr.yml` som `:build-logic:convention:test`.

Gemensamt för Android-moduler:
- Lint: `abortOnError = true`, varningar är inte fel, men `MissingTranslation`,
  `ExtraTranslation` och `HardcodedText` är fel. Ingen baseline.
- Enhetstester: JUnit 4 + Robolectric + Turbine + coroutines-test + androidx.test,
  `isIncludeAndroidResources = true`, en test-JVM åt gången med 1,5 GB heap.
- Bara `debug` har enhetstester (AGP 9-standard).

## Room (`:core:database`)

- Room 3 (`androidx.room3`, KSP2) via `tandem.android.room`. Databasen heter `TandemDatabase`
  (filen `tandem.db`, undantagen från backup som allt annat).
- **Schemat checkas in:** bygget exporterar `core/database/schemas/<databasklass>/<version>.json`.
  `pr.yml` fallerar ("Room schemas are committed") om bygget skapade eller ändrade en schemafil
  som inte är incheckad, och laddar då upp artefakten `room-schemas`. Eftersom inget byggs lokalt
  på servern: hämta artefakten (`gh run download <id> -n room-schemas -D core/database/schemas`)
  och checka in filerna oförändrade.
- **Version:** schemaversion 1 är den som 0.1.0 (den första release som innehåller databasen)
  skickas med, och `1.json` är nu **fryst**. Varje ändring av en entitet kräver från och med nu
  en ny version (2, 3 …), en migrering i `TandemMigrations` och ett fall i
  `TandemMigrationTest`; `1.json` får aldrig skrivas om. Version 2 (0.2.0) lägger till
  `cook_log` (`TandemMigrations.MIGRATION_1_2`, testad från en fil skapad ur `1.json`), version 3
  (0.2.0) `step.image_url` och markerar detaljer med stegbild för ny hämtning (`MIGRATION_2_3`,
  testad 1 → 3; synksidan i `SyncEngineTest`), version 4 (0.3.0) hela Fas 2 (`MIGRATION_3_4`,
  se "Fas 2 – kontrakt"; testad 3 → 4 och 1 → 4), version 5 (0.4.0) hela Fas S (`MIGRATION_4_5`,
  se "Fas S – kontrakt"; testad 4 → 5 och 1 → 5), version 7 (0.9.0) inkorgens `inbox_entry`
  (`MIGRATION_6_7`, se "Inkorgen för recept"; testad 6 → 7 och 1 → 7).
- **Migreringstester** (Robolectric) använder room3-testings `MigrationTestHelper`. Den läser
  schemafilerna som assets; `tandem.android.room` kopierar `schemas/` till enhetstesternas assets
  (uppgiften `copyRoomSchemasToUnitTestAssets<Variant>`, samma koppling som Room-pluginen gör för
  instrumenterade tester). Mappen finns också i systemegenskapen `tandem.roomSchemaDir`.
  `TandemMigrationTest` visar redan nu att en fil skapad från den incheckade `1.json` öppnas av
  koden (Room jämför identity hash), så ett schema som inte checkats in fångas även av testerna.

### Tabeller (plan 5.7)

Alla tabeller utom `server_account` och `outbox` har `account_id` först i nyckeln, och varje
DAO-funktion tar konto-id:t. Det finns inga SQL-främmande nycklar: `AccountDao.deleteAccountData`
tar bort ett kontos rader i alla tabeller i en transaktion (en `INSERT OR REPLACE` på kontot kan
alltså aldrig kaskadradera allt).

| Tabell | Innehåll |
|---|---|
| `server_account` | Kontospegel utan hemligheter (bas-URL, användar-, space- och hushålls-id, version, gruppnivå, tokenens id) |
| `recipe_overview` | Listdata. Nyckel `(account_id, server_id)` (unikt index); `local_id` är rowid och delas med `recipe_fts` |
| `recipe_detail` | Rå JSON + utdragna kolumner + lokalt läge (`pinned`, `last_viewed_local`, `portions_chosen`). En rad utan JSON är en "stubbe" med bara lokalt läge; offline = JSON finns |
| `step`, `ingredient` | Byggs om när detaljen sparas. Nyckel position (serverns `order` är inte unik) |
| `recipe_keyword`, `keyword`, `food`, `unit`, `meal_type`, `user_preference` | Referensdata |
| `meal_plan` | `from_date`/`to_date` som `yyyy-MM-dd` (serverns zon) + rå datetime; `local_id = server_id` för serverposter |
| `home_section`, `home_section_recipe` | Idag-karusellernas senaste svar (typ, ordnade recept-id, `fetched_at`) |
| `sync_state` | En rad per entitet: tidsstämpel, datum, full omläsning, matsedelsfönster, hash |
| `outbox` | Köade skrivningar (plan 5.7-kolumnerna, `state` PENDING/PAUSED/FAILED/IN_FLIGHT) |
| `recipe_fts` | FTS4, `unicode61 remove_diacritics=2`, över namn, beskrivning, nyckelord och ingrediensnamn |
| `cook_log` | Kokloggen (från 0.2.0): serverns poster (`local_id = server_id`) och "Klart!" från enheten (negativt `local_id`, `outbox_id` till sin outbox-rad), `state` SYNCED/PENDING/SENT/FAILED/DROPPED, se "Koklogg" nedan |

- **FTS hålls i synk för hand** (ingen external content, eftersom innehållet kommer från fyra
  tabeller): `RecipeDao`s skrivfunktioner (`applyIndex`, `upsertOverviews`, `replaceDetail`,
  `deleteRecipes`, `evictDetail`, `replaceKeywords`) skriver om FTS-raderna i samma transaktion.
  Skriv aldrig till recepttabellerna förbi dem.
- **Sökning** (`RecipeDao.observeRecipeList`): varje ord måste matcha, antingen som ordprefix
  någonstans i FTS-indexet eller som delsträng i namnet (`search_name`, gemener utan diakritiska
  tecken), så att "pasta" hittar "Svamppasta". Användarens text blir citerade prefixtermer, så
  FTS-operatorer kan inte ge syntaxfel. Filtren körs i SQL; sorteringen i Kotlin med en Collator
  för språket (svenska: å, ä, ö efter z), samma regler som fejkrepositoryt i `:core:testing`.
- **Indexets raderingsregel** (`applyIndex`): recept som saknas i `recipe/flat` raderas med allt
  som hör till dem (även osända outbox-rader), utom fästa recept med osända redigeringar. En tom
  lista raderar ingenting om inte `allowEmpty = true`.
- **Outbox:** `nextReady` ger lägsta id vars `depends_on` är klar (raderad) och som inte har en
  äldre rad för samma objekt kvar. `markFailed` markerar även alla beroende rader. Flera osända
  VIEW_LOG för samma recept slås ihop (`enqueueViewLog`). En FAILED loggrad (`VIEW_LOG`,
  `COOK_LOG`) håller inte tillbaka senare rader för samma recept.
- **Två databasfiler** (plan 6.2 Demoläge): `TandemDatabaseFactory.get(DatabaseKind.REAL | DEMO)`
  ger `tandem.db` respektive `tandem-demo.db` med samma schema. Hilt binder den riktiga som
  `TandemDatabase` (och alla DAO:er) och demodatabasen som `@DemoDatabase TandemDatabase`.
  `clear(kind)` tömmer en fil, `clearAccount(kind, id)` ett konto (utloggning).
- `mapper/` mappar rader till `core:model` och tillbaka (`Recipe.toDetailWrite`,
  `RecipeOverview.toOverviewWrite`, `RecipeListItem.toModel`, `MealPlanRow.toModel` ...).

## Repository-kontrakt (`:core:data`) och fakes (`:core:testing`)

Fas 1:s skärmar och synken arbetar mot gränssnitt i `:core:data` (KDoc:en anger trådning,
offline-beteende och felsemantik): `RecipeRepository`, `HomeRepository`, `SyncRepository`,
`PreferencesRepository` och `ServerStatusRepository`. Modellerna ligger i `:core:model` (ren
Kotlin, `kotlinx-datetime` för datum, beslut B2).

`:core:testing` har en fake för varje gränssnitt (`FakeRecipeRepository` m.fl.), deterministisk
exempeldata (`SampleRecipes`: svenska namn med å/ä/ö, bråk, rubrikrader, steg med timers),
`MainDispatcherRule` och `TandoorFixtures`, som läser de inspelade svaren i
`api-schema/fixtures/<version>/` från klassvägen. Används bara med `testImplementation`.

De riktiga implementationerna ligger i `:core:sync` och binds i `core/sync/.../di/SyncModule.kt`
(se "Synk" nedan); grundens tillfälliga `TemporaryFas1DataModule` är borttagen.

<!-- Fas 1b kontrakt -->
## Fas 1b – kontrakt (0.2.0 "laga")

Grunden för 0.2.0 (kokläge, timers med larm, "Klart!" + koklogg, fler inställningar,
diagnostik) lades först, så att banorna kan bygga parallellt mot samma typer. Allt nedan finns
på `main`; de riktiga implementationerna kommer från banorna.

### Rena typer (`:core:model`)

| Paket | Typer |
|---|---|
| `timer` | `CookTimer` (id, etikett, recept-id + stegindex, längd, `TimerState` RUNNING/PAUSED/RINGING/FINISHED, `endsAt`, `pausedRemaining`, `createdAt`) med de enda tillståndsövergångarna (`pause`, `resume`, `plusOneMinute`, `ring`, `stopRinging`, `remaining`, `isDue`, `CookTimer.start`), `MAX_PARALLEL_TIMERS` = 8. `TimerMode` IN_APP/CLOCK_APP, `TimerStartResult`, `TimerCapabilities` (notiser tillåtna/frågat, larmkanal på, exakta larm tillåtna/går att begära, fullskärmslarm, klockapp finns; `shouldAskForNotifications`, `alarmMayBeSilent`, `alarmMayBeLate`), `TimerSuggestion` + `TimerSuggestionSource` STEP_TIME/TEXT (med `textRange`) |
| `cooklog` | `CookLogDraft` (recept-id, hela portioner eller null, betyg 0–5 eller null, kommentar, `cookedAt`); `servingsOf(Double)` avrundar halvt uppåt, minst 1 |
| `settings` | `AppSettings` + `dynamicColor`, `cookTextScale` (`CookTextScale.STEPS` 0,85–2,0, A−/A+), `cookModeAlwaysDark`, `timerMode`, `syncInterval` (`SyncInterval` 15 min/1 h/6 h/manuellt, standard 15 min), `downloadAllRecipes`, `notificationPermissionAsked`, `exactAlarmPromptDismissed` |
| `diagnostics` | `DiagnosticsSnapshot` (versioner, `ColdStartTiming`, `FullSyncTiming` med receptantal), `LogExport` (text, valfri `content://`-URI, filnamn) |
| `notification` | `TandemNotificationChannel` (kanal-id, se nedan), `TandemNotificationIds` |

**Timerns klocka:** `endsAt` är **väggklocka** (`kotlin.time.Instant`), inte `elapsedRealtime`:
den sparas och ska överleva processdöd **och omstart** (den monotona klockan börjar om på 0 vid
varje start), och `AlarmManager.setAlarmClock` tar bara väggklocktid. Tidszonsbyten spelar
ingen roll. En manuell klockändring rättas av implementationen (`ACTION_TIME_CHANGED`, monoton
ankarpunkt i minnet, nytt larm); efter en omstart gäller sparad `endsAt` (en timer vars slut
passerade medan telefonen var av ringer direkt). Injicera `kotlin.time.Clock`
(`core:data` `ClockModule`, `Clock.System`); testerna använder `TestClock`.

### Gränssnitt (`:core:data`)

| Gränssnitt | Implementeras av | Innehåll |
|---|---|---|
| `timer.TimerController` | timerbanan i `:core:timer` | `timers`/`capabilities` (StateFlow), `start` → `TimerStartResult`, `pause`, `resume`, `addOneMinute`, `cancel`, `stopRinging`, `clearFinished`, `onNotificationPermissionResult`, `refreshCapabilities` |
| `cooklog.CookLogRepository` | kokloggsbanan i `:core:sync` (outbox `COOK_LOG`) | `logCooked(CookLogDraft)` (lokalt direkt + outbox), `observePendingCount()` |
| `settings.SettingsRepository` | **klar** i `:core:data` (`DefaultSettingsRepository`, nycklarna i `PreferencesSettingsStore`) | `settings` + en setter per Fas 1b-inställning; tema finns kvar i `AppearanceRepository` |
| `diagnostics.DiagnosticsRepository` | inställnings-/diagnostikbanan | `observeDiagnostics`, `recordColdStart` (`:app`), `recordFullSync` (`:core:sync`), `exportLog` (tvättad som kraschloggen) |

**Behörighet i sammanhanget:** innan den första `start` tittar UI:t på
`capabilities.shouldAskForNotifications`; är den sann startar featuren själv systemdialogen
(`ActivityResultContracts.RequestPermission` för `POST_NOTIFICATIONS`, inga core:timer-typer),
rapporterar svaret med `onNotificationPermissionResult` och startar timern oavsett svar. Aldrig
vid första start, aldrig råa behörighetsnamn i UI:t.

### Timerförslag (`:core:domain`)

`StepTimerSuggestions().suggest(stepText, stepTimeMinutes, languageTag)` → `List<TimerSuggestion>`:
`Step.time` först (om texten inte redan har exakt samma tid), sedan texttimers i textordning från
`TimerDetector`. `stepText` är den **renderade** instruktionen (`StepDisplay.instruction`) och
`textRange` pekar in i den. KDoc:en listar de svenska och engelska formerna; `languageTag` bryter
bara oavgjort (`TimerDetector.detect(text, preferredLanguage)`). **Intervall** ("ca 20–25
minuter", "mellan 10 och 12 minuter") kör till den **övre** gränsen och etiketten säger det
("ca 20–25 minuter (25 min)"); `TimerSuggestion.minDuration` har den undre (timerbanans beslut,
`maxDuration` finns kvar som läsbar egenskap = `duration`).

### Navigering

- `CookKey(recipeId, servings: Double? = null, startStep: Int = 0)` och `TimersKey`
  (`:feature:cook`, alla löpande timers). `servings = null` = receptets sparade val. Kokläget
  kopplas in i skalet genom att `:feature:shell` får `implementation(projects.feature.cook)` och
  en `entry<CookKey>`; detaljen och Idag får `onStartCooking`.
- Inställningarnas undersidor (`:feature:shell`, `navigation/SettingsKeys.kt`, alla `ShellKey`
  på Mer-flikens stack): `AppearanceSettingsKey`, `CookingSettingsKey`, `SyncSettingsKey`,
  `PermissionsKey` (översikt, inget tvingat steg) och `DiagnosticsKey`.
- Själva larmet (ringer på låst skärm) är en egen aktivitet, ingen Navigation 3-nyckel.

### Fakes (`:core:testing`) och tillfälliga bindningar (`:app`)

`FakeTimerController` (med `TestClock`, `advanceTimeBy`, `setCapabilities`, `mode`,
`clockAppRequests`), `FakeCookLogRepository`, `FakeSettingsRepository`,
`FakeDiagnosticsRepository` och `time.TestClock`.

Under bygget av 0.2.0 band `app/.../di/TemporaryFas1bModule.kt` tillfälliga
minnesimplementationer så att appen gick att köra innan banorna var klara. **Filen och alla tre
modulerna är borttagna** (0.2.0): `TimerController` binds i `:core:timer` (`TimerModule`),
`CookLogRepository` och `DiagnosticsRepository` i `:core:sync` (`SyncModule`),
`SettingsRepository` i `:core:data` (`DataModule`). Inga tillfälliga bindningar finns kvar.

### Notiskanaler (plan 8.7, bestämda nu, byts aldrig)

| Id | Kanal | Viktighet | Ljud | Ägare |
|---|---|---|---|---|
| `timer_alarm` | Timers (larm) | hög | larmljud, `USAGE_ALARM` | `:core:timer` |
| `timer_ongoing` | Pågående timers (nedräkning, Live Update; sedan enhetstestet också ringtjänstens tysta notis) | låg | tyst | `:core:timer` |
| `sync_problems` | Synkproblem (blockerad, utloggad, säkert läge) | låg | tyst | `:core:sync` |
| `server` | Server ("Tandoor uppdaterades", sedan 0.1.0) | standard | notis | `:core:sync` |
| `shopping` | Inköpslistan ("Anna lade till mjölk", Fas 4, bara när inställningen är på) | standard | notis | `:core:sync` |
| `meal_reminders` | Måltidspåminnelser ("Grädde går ut i morgon – 3 recept", Fas 4, valfri) | standard | notis | `:core:sync` |
| `import_done` | Import klar (en AI-import blev klar medan appen inte var på skärmen, sedan Fas 4:s komplettering) | standard | notis | `:core:sync` |

Varje modul skapar sina kanaler precis innan den postar, med värdena ur
`TandemNotificationChannel` och egna översatta namn. Dessutom skapar appen alla kanaler **en gång
vid varje start** (0.2.0): varje modul som postar binder en `NotificationChannelInstaller`
(`:core:data`, Hilt-set med `@IntoSet`; `:core:timer` för `timer_alarm`/`timer_ongoing`,
`:core:sync` för `server`) och `TandemApplication` anropar alla utanför huvudtråden. Då finns
kanalerna i systeminställningarna från första start och *Behörigheter* kan öppna larmkanalen
innan något har ringt. Att skapa en befintlig kanal ändrar bara namnet, aldrig användarens val.
`sync_problems` skapas inte än: inget postar i den. Ett id byts aldrig (användarens val i
systeminställningarna hänger på id:t); en ny kanal får ett nytt id. Notis-id:n:
`TandemNotificationIds` (server 1001, synkproblem 1101, inköpslistan 1201, ringtjänsten 2000, per
timer 3000–3999 nedräkning och 4000–4999 larm).

### Behörigheter per flavor (timerbanan implementerar)

| Behörighet | `sideload` | `play` | Varför |
|---|---|---|---|
| `POST_NOTIFICATIONS` | ✅ | ✅ | Notiser och larm; frågas vid första timern |
| `USE_EXACT_ALARM` | ✅ | – | Exakt larm utan fråga (Play begränsar den till larm-/kalenderappar) |
| `SCHEDULE_EXACT_ALARM` | – | ✅ | Användaren tillåter i systeminställningarna (`ACTION_REQUEST_SCHEDULE_EXACT_ALARM`, uppmaning i appen); annars inexakt larm (`setAndAllowWhileIdle`) med varning |
| `USE_FULL_SCREEN_INTENT` | ✅ | – | Larmet tar över låst skärm (kontrollera `canUseFullScreenIntent()`, går att återkalla); play får en heads-up-notis |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_SYSTEM_EXEMPTED` | ✅ | ✅ | Kort förgrundstjänst **bara medan larmet ringer**, typ `systemExempted` (tillåten för appar med exakta larm som fortsätter ett larm i bakgrunden). Ingen tjänst under nedräkningen |
| (typ `shortService`, ingen extra behörighet) | – | ✅ | Reserv i play när exakta larm saknas: ringer högst ca 3 min |
| `WAKE_LOCK` | ✅ | ✅ | Ljud/vibration medan det ringer med skärmen av |
| `VIBRATE` | ✅ | ✅ | Larmvibration |
| `RECEIVE_BOOT_COMPLETED` | ✅ | ✅ | Lägger tillbaka larmen efter omstart (även `ACTION_TIME_CHANGED`, `TIMEZONE_CHANGED`, `MY_PACKAGE_REPLACED`) |
| `POST_PROMOTED_NOTIFICATIONS` | ✅ | ✅ | Live Update för nedräkningen (Android 16) |
| `com.android.alarm.permission.SET_ALARM` + `<queries>` för `android.intent.action.SET_TIMER` | ✅ | ✅ | Läget "timer i klockappen" (`AlarmClock.ACTION_SET_TIMER`) och att se om en klockapp finns |

`:core:timer`s biblioteksmanifest deklarerar det gemensamma **och båda** exakta
larmbehörigheterna (Android Lint kräver en av dem för en `systemExempted`-tjänst);
`app/src/sideload/AndroidManifest.xml` tar bort `SCHEDULE_EXACT_ALARM` (`tools:node="remove"`) och
lägger till `USE_FULL_SCREEN_INTENT`, `app/src/play/AndroidManifest.xml` tar bort
`USE_EXACT_ALARM`. Fungerar `systemExempted` inte på en enhet byter timerbanan till
`mediaPlayback` och skriver varför här (se "Timers").

### Vem bygger vad

| Bana | Bygger på | Levererar |
|---|---|---|
| Timer (`:core:timer`) | `TimerController`, `CookTimer`, `TimerCapabilities`, `SettingsRepository.timerMode`, kanalerna, behörighetstabellen | Riktig `TimerController`, larm, notiser/Live Update, ringtjänst, omstart; tar bort `TemporaryFas1bTimerModule`; `TimerModule.MAX_PARALLEL_TIMERS` → `CookTimer.MAX_PARALLEL_TIMERS`; kompletterar `StepTimerSuggestions` |
| Kokläge (`:feature:cook`) | `CookKey`, `TimersKey`, `RecipeRepository`, `RecipeDisplay`, `StepTimerSuggestions`, `TimerController` (fake i tester), `SettingsRepository` (textstorlek, alltid mörkt) | Pager, ingredienser per steg, timerchips och -rad, surfplatta/vikbar, "Klart!"-sidan |
| Koklogg (`:core:sync`) | `CookLogRepository`, `CookLogDraft`, outboxens `COOK_LOG` | Riktig `CookLogRepository`; tar bort `TemporaryFas1bCookLogModule` |
| Inställningar och diagnostik (`:feature:shell`) | Inställningsnycklarna, `SettingsRepository`, `TimerController.capabilities`, `DiagnosticsRepository` | Undersidorna, behörighetsöversikten, diagnostik med export; tar bort `TemporaryFas1bDiagnosticsModule`; `SyncInterval` i `:core:sync` |
| CI | – | `tandoor-watch.yml`, Roborazzi-jämförelse, pseudospråk |
| Integration | allt ovan | kopplar ihop, tar bort `TemporaryFas1bModule.kt` |
<!-- /Fas 1b kontrakt -->

<!-- Fas 2 kontrakt -->
## Fas 2 – kontrakt (0.3.0 "handla & planera")

Grunden för 0.3.0 (inköpslista, butiker, matsedel, "Handla för veckan", böcker, favoriter, "Vill
laga", gästläge, kontobyte) lades först, så att fem banor kan bygga parallellt mot samma typer,
tabeller och nycklar. Allt nedan finns på `main`; de riktiga implementationerna kommer från
banorna. Fakta om servern: `api-schema/fixtures/2.6.13/FACTS.md` och `2.7.1/FACTS.md`, avsnitten
"Fas 2" (inspelade av `Phase2ContractTest`, se "Fas 2 – fakta" nedan).

### Rena typer (`:core:model`, `:core:domain`)

| Paket | Typer |
|---|---|
| `model.shopping` | `ShoppingEntry` (id negativt = bara på enheten, `isDelayed(now)`, `pending`), `ShoppingFood`, `ShoppingUnit`, `ShoppingRecipeLabel` (listrecept/måltid), `ShoppingList` (Tandoors namngivna listor), `ShoppingFilter`, `ShoppingEntryDraft`, `RecipeShoppingRequest`, `ShoppingChange` (Added/Checked/Removed), `ShoppingHistoryItem`, `ParsedIngredient`, `Supermarket` + `Aisle` + `SupermarketCategory` |
| `model.mealplan` | (finns) `MealType`, `MealPlanEntry` (+ `pending`); nya `MealPlanDraft` (`addToShopping`), `MealPlanUpdate` (`move` sätter båda datumen), `MealPlanConflict`, `MealTypeDraft`, `MealPlanDay`, `MealPlanWeek` (måndag först, `startOf`), `WeekShoppingPreview`/`WeekShoppingMeal`/`WeekShoppingIngredient`/`WeekShoppingSelection` |
| `model.book` | `RecipeBook` (`isOwn`, `canEdit`), `RecipeBookKind` BOOK/SMART/FAVORITES/WANT_TO_COOK, `RecipeBookEntry`, `RecipeBookStatus`, `WantToCook` (nyckelordet `vill-laga`, `filterSearch(id)`) |
| `model.account` | `SpaceRole` (`of(gruppnamn)`), `SpacePermissions` (`readOnly` för gäst utom i demoläget), `Household`, `AccountSummary` |
| `model.sync` | `ForegroundTarget` (ShoppingList, MealPlan(vecka)), `ForegroundSyncState`, `ForegroundPolling.intervalFor(serverns golv)` = max(golvet, 20 s), aldrig under 15 s |
| `domain.shopping` | `ShoppingWindowRule`: listans fönster (midnatt UTC − min(`shopping_recent_days`, 14) dagar), `missingEntry(...)` → KEEP/DELETED/AGED_OUT, `canDetectDeletions` (komplett svar under 1000 rader) |

### Gränssnitt (`:core:data`) och vem som implementerar

Alla är main-safe, följer det aktiva kontot, fungerar offline (skrivningar sparas direkt och köas)
och har en demoväg utan nät. **Gäst** (`SpacePermissions.readOnly`): varje skrivning ger
`DataProblem.READ_ONLY` innan något sparas; **någon annans bok**: `DataProblem.NOT_OWNER`.

| Gränssnitt | Bana | Innehåll |
|---|---|---|
| `shopping.ShoppingRepository` | inköp (`:core:sync`) | `observeEntries(filter)`, `observeLists`, `observePendingCount`, `observeChanges`, `add`/`addAll`, `addRecipe`, `setChecked`, `setDelayed`, `update`, `setLists`, `remove`, `removeListRecipe`, `clearChecked`, `refresh(full)`, `shareText`, `observeSuggestions`, `observeHistory` |
| `shopping.SupermarketRepository` | inköp | butiker med gångordning, kategorier, vald butik per enhet, `setFoodCategory`, `setFoodOnHand`, `reorderAisles` |
| `shopping.IngredientParser` | inköp | `parse(lines)` (servern, lokalt offline), `parseLocally(line)`; Tandoors parser **skapar livsmedel**, anropa den bara för text som läggs till |
| `mealplan.MealPlanRepository` | matsedel | `observeWeek`, `observeMeal`, `observeMealTypes`, `create`, `update`, `delete`, `createMealType`, `observeConflicts`/`resolveConflict`, `refresh`, `weekShoppingPreview`, `addWeekToShopping` |
| `book.RecipeBookRepository` | böcker | `observeBooks`/`observeBook`/`observeRecipes`, `observeFavorites` (allas, sammanslagna), `observeWantToCook`, `observeStatus`, `createBook`, `addToBook`, `removeFromBook`, `setFavorite` (egen favoritbok, skapas vid behov), `setWantToCook`, `refresh` |
| `account.AccountDirectory` | hushåll/konto | (utökar `AccountRepository` som eget gränssnitt) `observeAccounts`, `switchTo`, `observeHousehold`, `refreshHousehold` |
| `permissions.SpacePermissionsRepository` | hushåll/konto | `permissions` (grupp ur `/api/user-space/all_personal/`) |
| `sync.ForegroundSync` | synk | `keepFresh(target)`: samla medan skärmen är STARTED; pollar listan/matsedeln enligt fönsterregeln nedan |

`:core:sync` har kroken `engine/OutboxHandler` (+ `OutboxResult` Sent/Created/Dropped/Failed):
varje bana binder sin avsändare per outbox-entitet med `@IntoMap @StringKey(OutboxEntities.X)` i
en egen Hilt-modul (kartan deklareras i `di/OutboxHandlerModule`), så ingen bana behöver ändra
`OutboxSender`. `OutboxSender` sköter säkert läge, ordning, `refs`, id-omskrivningen efter en
CREATE och felreglerna (404 = raderat: släpps; 400 = FAILED med beroende rader; 401/403/429 och
kretsbrytaren stoppar; offline/5xx försöker igen).

### Room-schema 4 (`MIGRATION_3_4`, hela fasens enda migrering)

Tabellerna och migreringen är **slutliga för Fas 2**: banorna lägger till frågor i DAO:erna men
ingen tabell, kolumn eller version. Behövs ändå en ändring blir den 4 → 5 och samordnas här först.
`4.json` är incheckad; `TandemMigrationTest` prövar 3 → 4 och 1 → 4.

| Tabell | Nyckel | Innehåll |
|---|---|---|
| `shopping_entry` | `(account_id, local_id)`, unik `server_id` | livsmedel (id, namn, plural, gång), enhet, mängd, ordning, `checked`, `completed_at`/`delay_until`/`created_at`/`updated_at` (epoch ms), vem (id, namn), `list_recipe_id`, `ingredient_id`, `meal_plan_id`, recept (id, namn), `shopping_list_ids` (JSON), `fetched_at` |
| `shopping_list_recipe` | som ovan | namn, recept, måltid, portioner, skapare |
| `shopping_list` | `(account_id, id)` | Tandoors namngivna listor |
| `shopping_history` | `(account_id, entry_id)` | avbockade rader som åldrats ut (fönsterregeln), för "brukar köpa" |
| `supermarket`, `supermarket_category`, `supermarket_category_relation` | `(account_id, id)` | butiker, gångar, gångordning per butik (`relation_order`) |
| `recipe_book` | `(account_id, local_id)`, unik `server_id` | namn, ägare (id, namn), delad med (JSON), filter (id, `search`), ordning, `kind` (`RecipeBookKinds`) |
| `recipe_book_entry` | som ovan | `book_id` (server- eller lokalt id), `recipe_id` |
| `id_mapping` | `(account_id, entity, local_id)` | tillfälligt id → server-id (rensas inte i Fas 2; Fas S: `pruneMappings`, se "Fas 2:s rester") |

Nya kolumner: `outbox.refs`, `outbox.batch_key`, `outbox.updated_at`;
`server_account.household_name`, `server_account.shopping_min_autosync_seconds`;
`meal_plan.recipe_name`; `sync_state.delta_count` (default 0). Nya DAO:er: `ShoppingDao`,
`SupermarketDao`, `RecipeBookDao` (skelett) och `IdRewriteDao`; alla nya tabeller rensas av
`AccountDao.deleteAccountData`. Små tabeller (butiker, kategorier, listor, böcker) läses om helt
(plan 3.5); de har bara server-id (ingen skapas offline i Fas 2 utom böcker och poster).

### Outboxen: typer, beroenden och id-omskrivning (plan 5.7)

**Nyckelregeln:** serverposter har `local_id = server_id`. Ett objekt som skapas offline får ett
negativt id från `IdRewriteDao.nextLocalId` (aldrig återanvänt: lägre än allt tabellen, outboxen
och `id_mapping` haft), sparas med `server_id = null` och köas som `CREATE` med bara `local_id`.
Senare rader för samma objekt bär samma `local_id`; har objektet ett server-id bär raden bara
`server_id`. Rader för **andra** objekt som pekar på det (en post i ett nytt listrecept, en
måltid med en ny måltidstyp, en post i en ny bok) skriver det negativa id:t i payloaden, anger
fältet i `refs` (`OutboxRefs.encode(mapOf("list_recipe" to "shopping_list_recipe"))`, punkt för
nästlade fält, `meal_type.id`; en array som `ids` löses element för element) och sätter
`depends_on` till CREATE-raden.

**När CREATE besvaras** anropar avsändaren `IdRewriteDao.completeCreate` (via
`OutboxResult.Created`), som i **en** transaktion: sparar `id_mapping`, ger väntande rader för
objektet `server_id`, nycklar om den lokala raden till `local_id = server_id` (en kopia av samma
serverrad som en synk hunnit lagra tas bort), skriver om referenser i andra tabeller
(`shopping_entry.list_recipe_id`/`meal_plan_id`, `shopping_list_recipe.meal_plan_id`,
`meal_plan.meal_type_id`, `recipe_book_entry.book_id`) och tar bort CREATE-raden, vilket släpper
de beroende raderna. Payloadens referenser löses först precis före sändning (`OutboxRefs.resolve`
mot `id_mapping`). En skärm eller nyckel som håller ett gammalt negativt id löser det med
`IdRewriteDao.current`/`resolve`.

**Ordning:** lägsta `id` först; en rad väntar så länge dess `depends_on`-rad finns kvar (även
FAILED) och så länge en äldre rad för samma objekt finns. `OutboxDao.markFailed` (400) markerar
raden och alla som beror på den. `nextReadyBatch(batchKey)` ger redo rader med samma
`batch_key` (BULK_CHECK med samma värde → ett `POST .../bulk/`).

**Sammanslagning** (`OutboxDao.enqueue`, reglerna i `OutboxMerge`, gäller bara osända rader,
PENDING/PAUSED): PATCH efter CREATE → en CREATE med slutvärdena; PATCH efter PATCH → en PATCH
(första `base_snapshot` står kvar); DELETE efter CREATE → allt för objektet och allt som beror på
det försvinner, inget skickas; DELETE efter PATCH/BULK_CHECK → bara DELETE; BULK_CHECK efter
CREATE → `checked` i CREATE; BULK_CHECK/RECIPE_KEYWORDS efter samma op → sista värdet, och
tillbaka till `base_snapshot` (bocka av och på igen) tar ut varandra. CREATE, VIEW_LOG och
COOK_LOG slås aldrig ihop här.

| op | entitet | Anrop | Payload / `refs` / batch | Särskilt |
|---|---|---|---|---|
| CREATE | `shopping_entry` | `POST /api/shopping-list-entry/` | `{food:{name[,id]}, unit:{name}\|null, amount, shopping_lists:[{id}], list_recipe?, mealplan_id?}`; refs `list_recipe`, `mealplan_id` | `amount` krävs (400 utan), `food: null` ger 500; svaret har `id` → `Created` |
| PATCH | `shopping_entry` | `PATCH .../{id}/` | ändrade fält; `shopping_lists:[{id}]` för flytt (bumpar `updated_at`), `delay_until` (ångra = `1970-01-01T00:00:00Z`) | `completed_at` går inte att sätta (servern sätter den) |
| BULK_CHECK | `shopping_entry` | `POST .../bulk/` `{ids, checked}` | en rad per post, `base_snapshot {"checked": före}`, batch `shopping_entry:checked=true\|false`; refs `ids` | ett okänt/raderat id ger ändå 200 (ingen 404): inget att rensa |
| DELETE | `shopping_entry` | `DELETE .../{id}/` | – | 404 om redan raderad |
| CREATE | `shopping_list_recipe` | `POST /api/shopping-list-recipe/` `{recipe, servings, name, mealplan?}` (`mealplan` enligt schemat, inte prövat i sviten), sedan posterna som egna CREATE med `list_recipe` | refs `mealplan` | `recipe/{id}/shopping/` svarar bara `{msg}` (inga id) och kan inte kopplas till en måltid (500): använd inte för offline |
| PATCH/DELETE | `shopping_list_recipe` | `PATCH`/`DELETE .../{id}/` | `servings` skalar posterna; DELETE tar bort posterna | `PUT recipe/{id}/shopping/` med `servings: 0` ger 500; negativt tar bort |
| CREATE/PATCH/DELETE | `meal_plan` | `/api/meal-plan/` | `{title, recipe:{id,name}\|null, servings, note, from_date, to_date, meal_type:{id,name}, addshopping?}`; refs `meal_type.id`; PATCH med `base_snapshot` (fältjämförelse före sändning, plan 3.5) | flytt = båda datumen; DELETE tar bort måltidens poster |
| CREATE | `meal_type` | `POST /api/meal-type/` | `{name, time?, color?, order}` | delas av hela spacet |
| CREATE/DELETE | `recipe_book` | `/api/recipe-book/` | `{name, description, shared:[{id}], filter}` (`shared` krävs) | bara egna böcker |
| CREATE/DELETE | `recipe_book_entry` | `POST /api/recipe-book-entry/` `{book, recipe}`, `DELETE .../{id}/` | refs `book` | 400 "unique set" om receptet redan finns |
| RECIPE_KEYWORDS | `recipe` | `PATCH /api/recipe/{id}/` `{keywords:[...hela listan]}` | `{"keywords": {"vill-laga": true}}`, `base_snapshot` med före-värdet | läs receptet färskt före sändning; gäst får 403 |
| PATCH | `food` | `PATCH /api/food/{id}/` | `supermarket_category:{id,name}\|null`, `food_onhand` | gång och "har hemma" gäller hela spacet/hushållet |
| PATCH | `supermarket_category_relation` | `PATCH .../{id}/` `{order}` | – | butikens lista sorteras på `order` |
| PATCH | `user_preference` | `PATCH /api/user-preference/{user}/` | t.ex. `shopping_add_onhand` | `server_id` = användar-id; någon annans → 404 |

### Synk: fönsterregeln och polling (plan 3.5)

- **Inköpslistan:** delta med `updated_after=<serverns senaste timestamp>` (**URL-kodat**: ett
  okodat `+` i offseten blir mellanslag och Tandoor svarar då med hela listan) och `page_size=200`;
  var 10:e gång (`sync_state.delta_count`) och vid start en full omläsning. En lagrad rad som saknas
  i en full omläsning avgörs av `ShoppingWindowRule.missingEntry`: osänd/ändrad → behåll;
  oavbockad → raderad (outbox-raderna släpps utan att skickas); avbockad minst en dag inne i
  fönstret → raderad; äldre → `shopping_history`. Ett svar med 1000 rader (eller ofullständigt)
  raderar ingenting. Outboxen töms **före** omläsningen.
- **Polling medan listan är öppen:** `ForegroundSync.keepFresh(ShoppingList)` var
  `ForegroundPolling.intervalFor(server_account.shopping_min_autosync_seconds)` (20 s med
  Tandoors standard "5"), aldrig i demoläget eller när `SyncGuard` pausar. Två telefoner ser
  varandras avbockningar inom 30 s (Fas 2 "Klart när").
- **Matsedeln:** fönstret −14..+42 dagar läses om och jämförs (finns sedan Fas 1,
  `MealPlanDao.replaceWindow` lämnar poster med osända rader); med Veckan öppen högst var 60:e s.
- **Små tabeller** (butiker, kategorier, listor, böcker och poster): full omläsning med de andra
  små tabellerna (start högst 1/h, var 6:e timme).

### Navigering och moduler

| Modul | Nycklar | Routes |
|---|---|---|
| `:feature:shopping` (ny) | `ShoppingListKey(listId?, supermarketId?)`, `StoreModeKey(listId?, supermarketId?)` (helskärm på alla bredder), `ShoppingListChoiceKey`, `ShoppingHistoryKey` | `ShoppingRoute`, `StoreModeRoute`, `ShoppingListChoiceRoute`, `ShoppingHistoryRoute` |
| `:feature:mealplan` (ny) | `WeekAgendaKey(weekStart?)`, `PlanMealKey(date, mealTypeId?, mealPlanId?, recipeId?)`, `WeekShoppingKey(weekStart)`; datum som `yyyy-MM-dd`-strängar | `WeekRoute`, `PlanMealRoute`, `WeekShoppingRoute` |
| `:feature:recipes` | `BooksKey`, `BookDetailKey(bookId)`, `FavoritesKey`, `WantToCookKey` | `books/BookRoutes.kt`: `BooksRoute`, `BookDetailRoute`, `FavoritesRoute`, `WantToCookRoute` (strängar i `strings_books.xml`) |

Skalet: flikarnas rötter är fortfarande `WeekKey` och `ShoppingKey`; `ShellFeatures` har en
funktion per route och `TandemShell` en `entry` per nyckel (recept → `RecipeDetailKey`, "Laga" →
`CookKey`, "Handla för veckan" → `WeekShoppingKey`, listan efter → Handla-fliken). Ingången till
böckerna (chips i Recept, raden under Mer) lägger böckernas bana till. Integrationen tog bort
Fas 0:s `PlaceholderTab` (och dess strängar): skalets tester ritar `TabStub` (testkod: flikens
titel, demobannern och en rad text) i stället för de riktiga skärmarna.
Nyckeltester: `ShoppingKeysTest`, `MealPlanKeysTest`, `BookKeysTest`.

### Fakes (`:core:testing`) och tillfälliga bindningar (`:app`)

`Fas2Fakes.kt`: `FakeShoppingRepository`, `FakeSupermarketRepository`, `FakeIngredientParser`,
`FakeMealPlanRepository`, `FakeRecipeBookRepository`, `FakeAccountDirectory`,
`FakeSpacePermissionsRepository`, `FakeForegroundSync`, `SampleShopping` och `sampleMeal`
(negativa id för nya objekt, `readOnly`, `failure`). `Fas2FakesTest` prövar dem.

`app/.../di/TemporaryFas2Module.kt` band tomma stand-ins under fasen; varje bana tog bort sin
modul när den band den riktiga, och filen finns inte längre (0.3.0: alla gränssnitt binds av
`:core:sync`).

### Fas 2 – fakta (2.6.13 och 2.7.1 beter sig likadant)

`Phase2ContractTest` körs i `contract.yml` efter Fas 1 (push kör nu **2.6.13 och 2.7.1**). Steget
före lägger kontraktsanvändaren och den andra medlemmen i ett hushåll, skapar en gästmedlem och
tre avbockade poster 30/10/3 dagar bakåt (API:t kan inte sätta `completed_at`). Testet jämför
`EXPECTED` (det appen bygger på) och fäller körningen vid avvikelse; resten spelas in och
jämförs nattligen av `tandoor-watch` (`report.py` läser nu också `fas2/observed-facts.json`).
Inspelningarna ligger i `api-schema/fixtures/<version>/fas2/`. Det viktigaste:

- Inköpslistan: posten har `food` (`FoodShopping` med nästlad `supermarket_category`), `unit`,
  `amount` (decimal), `created_by` (helt användarobjekt), `list_recipe_data` (med `meal_plan_data`).
  PATCH av `checked` och bulk bumpar `updated_at`; bulkens `shopping_lists_add` gör det **inte**,
  PATCH av `shopping_lists` gör det. Fönstret: midnatt UTC − min(dagar, 14).
- `mealplan_autoadd_shopping` gör **ingenting** på servern när en måltid skapas via API:t: bara
  `addshopping: true` lägger på listan (då med `shopping: true`). Appen följer webben: rutan
  "Lägg på listan" startar som inställningen och skickar `addshopping` när den är ikryssad.
- Tidszon: en måltid listas under serverns lokala datum för `to_date`; ett rent datum får
  måltidstypens tid; 23:30Z blir nästa dag. PATCH av bara `from_date` lämnar `to_date`.
- Appens egna skrivformer står i `EXPECTED` (granskningen före 0.3.0), inte bara varianter som
  appen inte skickar: "Köp nu" med `delay_until: "1970-01-01T00:00:00Z"`
  (`ShoppingPayloads.NOT_DELAYED`; 200, posten listas och är inte längre fördröjd) och flytt med
  **båda** datumen som naiva serverlokala tider (`MealPlanDates.toServer`, `2000-01-19T18:00:00`;
  200, listas på måldagen och inte på den gamla).
- Böcker: en delad medlem kan **lägga till** poster i någon annans bok (201) men inte ta bort
  (403) eller ändra boken (403). Appen visar ändå skrivknappar bara för egna böcker (plan 3.7).
  `CustomFilter.search` måste vara id:n (`{"keywords_or":[8]}`), objekt ger 500 i receptlistan.
- Gäst: listan, matsedeln och böckerna går att skapa poster i (201), bulk och receptändringar ger
  403. Appen är ändå skrivskyddad för gäster (#42).
- 404-kroppar: `{"detail": "No <Modell> matches the given query."}` för GET/PATCH/DELETE av en
  raderad post, lista recept, måltid, bok eller bokpost.
- `shopping_min_autosync_interval` är en **sträng** ("5"); `shopping_share` finns inte i 2.6/2.7.
  Hushållet läses ur `/api/user-space/all_personal/` (`/api/household/` ger 403 för icke-admin).

### Vem bygger vad

| Bana | Bygger på | Levererar (tar bort) |
|---|---|---|
| Inköp (`:feature:shopping`, `:core:sync`, `:core:network`) | `ShoppingRepository`, `SupermarketRepository`, `IngredientParser`, `shopping_*`/`supermarket*`-tabellerna, `OutboxHandler` för `shopping_entry`, `shopping_list_recipe`, `food`, `supermarket_category_relation` | Listan grupperad efter gångordning, "köp senare", fritext, butiksläge, dela som text, listval, "Lägg på listan" i receptdetaljen (#9–#14); DTO:er och tjänster för sina endpoints (egna filer) med rader i `DtoFixturesTest`; `TemporaryFas2ShoppingModule` |
| Matsedel (`:feature:mealplan`, `:core:sync`, `:core:network`) | `MealPlanRepository`, `meal_plan`/`meal_type`, `OutboxHandler` för `meal_plan`, `meal_type` | Veckan (agenda, veckorutnät på surfplatta), planera/flytta/radera, konfliktdialogen, "Handla för veckan" utan dubbletter (#15–#16); `TemporaryFas2MealPlanModule` |
| Böcker (`:feature:recipes`, `:core:sync`, `:core:network`) | `RecipeBookRepository`, `recipe_book*`, `WantToCook`, `OutboxHandler` för `recipe_book`, `recipe_book_entry`, `recipe` (RECIPE_KEYWORDS) | Böcker, Favoriter per person, "Vill laga", knapparna i receptdetaljen, chips i Recept, raden under Mer (#17); `TemporaryFas2BookModule` |
| Hushåll och konton (`:feature:shell`, `:core:data`, `:core:sync`) | `AccountDirectory`, `SpacePermissionsRepository`, `server_account.household_name`, `SpaceRole` | Kontobyte (Stitch `konto_servrar`), hushållets namn på kontokortet, gästläget i hela appen (#42), `OutboxHandler` för `user_preference`; `TemporaryFas2AccountModule` |
| Synk (`:core:sync`) | `ForegroundSync`, `ShoppingWindowRule`, `OutboxDao.enqueue/nextReadyBatch`, `IdRewriteDao`, `sync_state.delta_count` | Delta + full omläsning med fönsterregeln och arkivering, polling, små tabeller (butiker, listor, böcker), rensning före tömning, demoinnehåll för Fas 2; `TemporaryFas2SyncModule` |
| Integration | allt ovan | kopplar ihop, tar bort `TemporaryFas2Module.kt`, röktest för Fas 2 |
<!-- /Fas 2 kontrakt -->

<!-- Fas S kontrakt -->
## Fas S – kontrakt (0.4.0 "Skafferi & drycker")

Grunden för 0.4.0 (skafferi, Kan laga nu, Använd upp, Packa upp, basvaror, streckkod, kvitto, foto
av kylen och drycker; plan §8.8, §10 Fas S, B20–B23) lades först, så att sex banor kan bygga
parallellt mot samma typer, tabeller, outbox-typer och nycklar. Allt nedan finns på `main`; de
riktiga implementationerna kommer från banorna. Fakta om servern: `api-schema/fixtures/2.6.13/FACTS.md`
och `2.7.1/FACTS.md`, avsnitten "Fas S" (`PhaseSContractTest`, se "Fas S – fakta" nedan).

### Moduler och var Hemma bor

| Modul | Typ | Innehåll |
|---|---|---|
| `:feature:pantry` (ny) | `tandem.android.feature` | Hemma: skafferiet per plats, en plats, lägg till/ändra post, Packa upp, Kan laga nu (Har allt / Saknar 1 / Saknar 2, Överraska mig, Använd upp), Basvaror |
| `:feature:scan` (ny) | `tandem.android.feature` + CameraX + ML Kit (bundlat) | Streckkod, kvitto, foto av kylen, den gemensamma granskningslistan **och Inställningar → AI** (nyckel, tjänst, modell, varningen; bredvid fotot av kylen, så att ai-foto-banan äger både sidan och nyckeln) |
| `:feature:recipes` | (finns) | Drycker: listan, en dryck, kopplingsväljaren, "Ny dryck" (en dryck är ett recept, B20) |
| `:core:ai` (ny) | Android-bibliotek + Hilt | `FridgeVision`-implementationen: Claude via `anthropic-java`, Gemini och OpenAI via REST. Beror på `core:{data,model,datastore,common}`, **aldrig** på `core:network` (ingen Tandoor-interceptor, header, token eller cookie kan nå AI-anropen) |

Varför så: skanning är en egen yta med kamera och tunga beroenden, så den hålls ur
`feature:pantry`; `core:ai` är ett eget lager (det enda som läser AI-nyckeln) i stället för en del
av `core:sync`, som annars skulle få både Tandoor- och AI-klienterna.

**Hemma i navigeringen** (plan §6.1 behåller fem flikar: Idag, Recept, Veckan, Handla, Mer):

- **Mer:** första raden "Hemma" (`PantryKey`), före böckerna; "Inställningar → AI" (`AiSettingsKey`)
  bland inställningarna, en sida bredvid listan på breda fönster (`isMorePage`).
- **Idag:** avsnitten "Kan laga nu" (`MakeNowKey()`, de första i Har allt) och "Går ut snart"
  (`MakeNowKey(useUpFirst = true)`, "Grädden går ut i morgon – 4 recept").
- **Handla:** "Packa upp" (`UnpackKey`) efter de avbockade varorna när något bockats av i dag.
- **Recept:** ett chip "Drycker" bland samlingarna (`DrinksKey`); receptvyn får "Passar med" och
  drycken "Passar till" (`PairingPickerKey`).
- **Surfplatta:** ingen sjätte rail-post (samma fem flikar på alla bredder); Hemma och Kan laga nu
  visas i två kolumner (plan §10 "Klart när").

Ingångarna läggs till av banorna (hemma-ui, drycker, ai-foto); grunden kopplar bara in sidorna i
skalet, så att inga referensbilder ändras i grunden. Alla nya sidor visade först `core:ui`
`placeholder/PlaceholderPage`, som togs bort vid integrationen (se "Integration av Fas S").

### Navigering

| Modul | Nycklar (alla `@Serializable`, tester `PantryKeysTest`, `ScanKeysTest`, `DrinkKeysTest`) | Route |
|---|---|---|
| `:feature:pantry` | `PantryDestination`: `PantryKey`, `PantryLocationKey(locationId)`, `PantryEntryKey(entryId?, locationId?)` (helskärm), `UnpackKey`, `MakeNowKey(useUpFirst)`, `StaplesKey` | `PantryRoute(key, onNavigate, onOpenRecipe, onBack)` |
| `:feature:scan` | `ScanDestination`: `BarcodeScanKey(locationId?)`, `ReceiptScanKey(locationId?)`, `FridgeScanKey(locationId?)`, `ScanReviewKey(sessionId)` (alla helskärm), `AiSettingsKey` | `ScanRoute(key, onNavigate, onBack)` |
| `:feature:recipes` | `DrinkDestination`: `DrinksKey(type?)`, `DrinkDetailKey(recipeId)`, `PairingPickerKey(recipeId)`, `CreateDrinkKey(pairWithRecipeId?)` (helskärm) | `drinks/DrinkRoutes.kt` `DrinkRoute(key, onNavigate, onOpenRecipe, onBack)` |

Skalet har **en** funktion per modul i `ShellFeatures` (`Pantry`, `Scan`, `Drinks`) och en `entry`
per nyckel i `TandemShell`; `onNavigate` öppnar vilken nyckel som helst som skalet känner (även
mellan modulerna, t.ex. Hemma → `BarcodeScanKey`). En bana som behöver en ny återuppringning (t.ex.
receptarket för "Lägg det som saknas på listan") lägger till den i sin route och i skalet.
`ScanReviewKey.sessionId` pekar på granskningen i minnet i `feature:scan`; efter processdöd är den
borta och sidan erbjuder att skanna igen.

### Rena typer (`:core:model`)

| Paket | Typer |
|---|---|
| `model.pantry` | `InventoryLocation` (id negativt = bara på enheten), `PantryFood`, `PantryUnit`, `InventoryEntry` (`isEmpty`, `daysLeft`, `expiresSoon`, `EXPIRING_SOON_DAYS = 3`), `PantryGroup`, `InventoryEntryDraft`, `InventoryEntryUpdate`, `ExpiryChoice` (+3 dagar, +1 vecka, +1 månad, +3 månader, inget; `forLocation` ger frysen längre val), `UnpackItem`, `UnpackChoice`, `Staple` |
| `model.makenow` | `MakeNowGroup` HAS_ALL/MISSING_1/MISSING_2 (`of(n)`), `MissingFood`, `ExpiringFood`, `MakeNowRecipe`, `MakeNowFilter` (nyckelord, tid, måltidstyp), `MakeNowState` (`refreshing`, `stale`) |
| `model.scan` | `ScanSource` BARCODE/RECEIPT/FRIDGE, `FoodMatchVia`, `MatchedFood`, **`ScanReviewItem`** (text, matchat livsmedel eller inget, mängd, enhet, plats, utgångsdatum, streckkod, AI:ns säkerhet och anteckning, `include`, `learn`; `ready`), `BarcodeProduct`, `BarcodeLookupResult`, `FoodAlias` (`MAX_LENGTH = 128`), `FoodAliasKind`, `ReceiptLine`, `ReceiptLineKind`, `ReceiptItem` |
| `model.drink` | `DrinkKeywords` (`Dryck`, `Passar med`, typerna), `Drink`, `Pairing` (`isTypeOnly`), `RecipePairings`, `DrinkDraft` |
| `model.ai` | `AiProvider` CLAUDE (`claude-opus-5-5`)/GEMINI (`gemini-2.5-flash-lite`)/OPENAI (`gpt-5-nano`) med `defaultModel` och `officialBaseUrl` (se "Foto av kylen"), `AiSettings` (**utan nyckel**, bara `hasKey`; `effectiveModel`, `fridgePhotoAvailable`, `warningAcknowledged`), `RecognizedItem`, `FridgeVisionError` (NoKey, InvalidKey, QuotaOrRateLimit, Refusal, Network, Unparseable, DemoMode), `FridgeVisionResult` |

### Gränssnitt (`:core:data`, `:core:datastore`) och vem som implementerar

Samma regler som Fas 2: main-safe, följer det aktiva kontot, fungerar offline (skrivningar sparas
direkt och köas), en demoväg utan nät, och gäster (`SpacePermissions.readOnly`) får
`DataProblem.READ_ONLY` innan något sparas.

| Gränssnitt | Bana | Innehåll |
|---|---|---|
| `pantry.PantryRepository` | hemma-data (`:core:sync`) | platser (bara kontots hushåll: Tandoor listar hela spacet), skafferiet per plats, en post, `observeExpiring(today, days)` (indata till `UseUpRanking`), `observeAvailableFoodIds`, skapa/ändra/radera, "Slut" (`markEmpty` = mängd 0), "−1" (`decrement`), Packa upp (`observeUnpackable`, `unpack`), `refresh` |
| `pantry.StaplesRepository` | hemma-data | basvarorna med *har hemma*, förslagen en gång (`observeSuggestionsShown`), `addStaples`, `removeStaple`, `setOnHand` (i batch) |
| `pantry.MakeNowRepository` | hemma-data | `observe(filter, today)` (tre `makenow`-anrop, minsta N vinner, Använd upp först), `refresh`, `missingFoods(recipeId)` (lokalt med `MissingIngredients`), `surprise(group, filter)` |
| `scan.FoodAliasRepository` | skanning | inlärda koder och kvittonamn som `FOOD_ALIAS`: `observeAliases`, `find(text)` (utan versaler), `learn`, `forget`, `refresh` |
| `scan.BarcodeLookup` | skanning | Open Food Facts `GET /api/v2/product/{ean}`: **bara koden**, User-Agent `Tandem/<versionName> (+https://github.com/Demacish/tandem)`, en **egen OkHttp-klient** utan Tandoors interceptors/headers/token/cookies, svaret (även "finns inte") cachat i `barcode_product`; aldrig i demoläget |
| `drink.DrinkRepository` | drycker | drycker (per typ), typerna, kopplingsnyckelorden, kopplingar åt båda håll (`observeRecipePairings`), `observeIsDrink`, `addPairing`/`addNewPairing`/`removePairing`, `createDrink`, `refresh` |
| `ai.AiSettingsRepository` | ai-foto | tjänst, modell, egen bas-URL (https), `storeKey`/`removeKey` (**skrivskyddad nyckel**: inget returnerar den), `acknowledgeWarning` |
| `ai.FridgeVision` | ai-foto (`:core:ai`, binds redan av `AiModule`) | foto (JPEG, skalat till 1600 px) → `FridgeVisionResult`; inga automatiska omförsök |
| `core:datastore` `AiKeyStore` | ai-foto | **det smala nyckel-API:t**: `providersWithKey`, `store`, `remove`, `useKey(provider) { key -> … }` (nyckeln lämnar aldrig blocket), `clearAll`; fil `files/datastore/secure_ai_keys.pb` (`DatastoreFiles.SECURE_AI_KEYS`), krypterad med samma Keystore-AEAD som kontona. Features når aldrig `core:datastore` (checkModuleGraph), så bara `core:ai` läser nyckeln |

**AI-nyckeln (B22):** lagras bara krypterad (`AiKeyStore`), loggas aldrig, finns aldrig i
diagnostik, kraschlogg, export, backup (hela `file`-domänen är undantagen i
`data_extraction_rules.xml`, `allowBackup=false`), skärmbilder, testfixturer eller CI-loggar.
Fältet är ett lösenordsfält. Funktionen är dold utan nyckel, **märkt experimentell**, och första
gången visas varningen att AI:n kan missa varor eller hitta på sådana som inte finns
(`AiSettings.warningAcknowledged`); granskningslistan påminner om detsamma. Testerna använder
fejkade nycklar (`sk-test-not-a-real-key`) och fejkade servrar, aldrig ett riktigt AI-API.

### Ren logik (`:core:domain`)

| Typ | Innehåll |
|---|---|
| `pantry.MissingIngredients` | `missing(ingredients, foods: Map<Long, FoodAvailability>)` → `List<MissingFood>` med Tandoors regler (har hemma eller lager > 0; ersättning; `ignore_shopping` om inte recept; rubriker och fritext räknas inte; varje livsmedel en gång). `FoodAvailability(foodId, onHand, inStock, substituteOnHand, substituteIds, ignoreShopping, isRecipe)`. Känd lucka: ett syskon/barn som bara finns i lagret ses inte |
| `pantry.UseUpRanking` | `rank(recipes, recipeFoods, pantry, today, days = 3)`: recept med en vara som går ut inom 3 dagar först (tidigast först, sedan fler), annars serverns ordning; `expiringByFood` |
| `scan.ReceiptLineFilter` | `classify(line)` → `ReceiptLineKind`, `items(lines)` → `ReceiptItem` utan pris; ett första skelett (summa, moms, pant, rabatt, kort, rubrik) som skanningsbanan fyller i |

### Room-schema 5 (`MIGRATION_4_5`) och 6 (`MIGRATION_5_6`)

Tabellerna och migreringen var **slutliga för Fas S-banorna**: de lade till frågor i sina DAO:er men
ingen tabell, kolumn eller version. `5.json` är incheckad; `TandemMigrationTest` prövar 4 → 5;
`OutboxPhaseSTest` prövar id-omskrivningen och sammanslagningen. **Schema 6** (kompletteringen,
fortfarande 0.4.0) lägger bara till livsmedelsträdet i `food` (`parent_id`,
`substitute_siblings`, `substitute_children`, se "Komplettering av Fas S"); `TandemMigrationTest`
prövar 5 → 6 och 1 → 6.

| Tabell | Nyckel | Innehåll | DAO (bana) |
|---|---|---|---|
| `inventory_location` | `(account_id, local_id)`, unik `server_id` | namn, `is_freezer`, `household_id`/`household_name` (avsändaren bygger hela platsen ur dem), `location_order` (enhetens ordning), `fetched_at` | `PantryDao` (hemma-data) |
| `inventory_entry` | som ovan; index plats, livsmedel, `expires` | `location_id` (server- eller tillfälligt id), `sub_location`, `code` (Tandoors, ingen streckkod), livsmedel (id, namn, plural), enhet (id, namn), `amount`, `expires` `yyyy-MM-dd`, `note`, skapare, `created_at`, `fetched_at` | `PantryDao` |
| `food_alias` | som ovan; index `alias_key` | `alias` (`param_1`), `alias_key` (gemener, trimmad), `food_name` (`param_2`), `food_id`, `kind` (`FoodAliasKinds` BARCODE/RECEIPT/OTHER), `automation_name`, `disabled` | `FoodAliasDao` (skanning) |
| `barcode_product` | `(account_id, ean)` | Open Food Facts: `found`, namn, märke, mängd, `fetched_at` | `BarcodeProductDao` (skanning) |
| `make_now` | `(account_id, recipe_id)`; index `missing_count` | 0/1/2, `missing_foods` (JSON, när raden visats), `fetched_at` | `MakeNowDao` (hemma-data) |
| `staple` | `(account_id, name_key)` | basvaran (namn, `food_id`, `added_at`); *har hemma* ligger i Tandoor | `StapleDao` (hemma-data) |
| `drink_draft` | `(account_id, local_id)` | en dryck skapad offline: namn, beskrivning, portioner, nyckelord (JSON), `image_path` (app-privat kopia), `created_at` | `DrinkDraftDao` (drycker) |

Nya kolumner: `food.substitute_on_hand` (standard 0, serverns `substitute_onhand`),
`food.substitute_ids` (standard `[]`, de direkta ersättningarnas id), `food.recipe_id`. Dryckernas
kopplingar behöver ingen egen tabell: `keyword` har redan `parent_id` och `full_name`, och
`recipe_keyword` kopplar recept och nyckelord (en dryck = ett recept med `Dryck`, en koppling = ett
nyckelord under `Passar med`). Alla nya tabeller rensas av `AccountDao.deleteAccountData`
(`AccountIsolationTest`).

### Outboxen (Fas S)

Samma regler som Fas 2 (tillfälliga negativa id ur `IdRewriteDao.nextLocalId`, `refs`,
`depends_on`, `completeCreate` i en transaktion). `nextLocalId` och `completeCreate` klarar nu även
platser (posterna följer med: `inventory_entry.location_id` skrivs om), poster, alias, nyckelord
(barnens `parent_id` och `recipe_keyword` följer med) och drycker (`drink_draft`-raden tas bort,
väntande `RECIPE_IMAGE` får server-id).

| op | entitet | Anrop | Payload / `refs` / batch | Särskilt (FACTS "Fas S") |
|---|---|---|---|---|
| CREATE/PATCH/DELETE | `inventory_location` | `/api/inventory-location/` | `{name, is_freezer}`; avsändaren lägger till `household: {id, name}` | hushåll krävs (400); DELETE tar postarna med sig |
| CREATE/PATCH/DELETE | `inventory_entry` | `/api/inventory-entry/` | `{inventory_location: <id>, food: {name[,id]}, unit: {name}, amount, expires, note, sub_location}`; refs `{"inventory_location": "inventory_location"}`; avsändaren byter id:t mot **hela** platsen | enhet krävs (null = 400); en plats med annat namn döps om; "Slut" = PATCH `{amount: 0}` |
| PATCH | `food` | `PATCH /api/food/{id}/` | `{food_onhand}` (Fas 2, ett livsmedel) | per hushåll |
| **BATCH_ON_HAND** (ny) | `food` | `PUT /api/food/batch_update/` `{foods: [ids], on_hand}` | en rad per livsmedel (`server_id` = id), `{"on_hand": true}`, bas `{"on_hand": <före>}`, batch `food:on_hand=true\|false` | svaret `{}`; slås ihop som BULK_CHECK (sista värdet, tillbaka till basen tar ut varandra) |
| CREATE/PATCH/DELETE | `food_alias` | `/api/automation/` | `{type: "FOOD_ALIAS", name: "Tandem: streckkod"\|"Tandem: kvitto", description: "", param_1, param_2}` | ≤ 128 tecken (129 = 400); gäst 403; ingen unikhet på servern |
| CREATE | `keyword` | `POST /api/keyword/`, sedan `PUT /api/keyword/{id}/move/{parent}/` | `{name, parent?}` (parent kan vara tillfälligt: refs `{"parent": "keyword"}`) | POST ignorerar `parent`; samma namn (även annan versal) = samma id |
| RECIPE_KEYWORDS | `recipe` | `PATCH /api/recipe/{id}/` `{keywords: [...hela listan]}` | fälten i `RecipeKeywordFields`: `"keywords": {"vill-laga": bool}` (Fas 2), **`"keyword:<id>": bool`** (koppling/typ på id), **`"pairing:<namn>": true`** (ny koppling under "Passar med", skapas och flyttas först) | läs receptet färskt (PATCH ersätter listan); fälten slås ihop ett och ett och baserna slås ihop, så "Vill laga" och kopplingar på samma recept aldrig tar ut varandra; drycker-banan utökar `RecipeKeywordsOutboxHandler` med de nya fälten |
| CREATE | `drink` | `POST /api/recipe/` `{name, description, keywords: [{name}...], servings, steps: [], internal: true}` | ur `drink_draft` (tillfälligt id) | utan `steps` = 400, `internal` blir annars false |
| **RECIPE_IMAGE** (ny) | `drink` | `PUT /api/recipe/{id}/image/` (multipart `image`) | `{"file": "<app-privat sökväg>"}`, `depends_on` CREATE; en nyare bild ersätter en osänd | POST = 405 |

`OutboxHealth.kindOf` visar de nya raderna som "Övrigt" tills banorna lägger till egna
`OutboxKind` (med strängar i skalets diagnostik).

### Fas S – fakta (2.6.13, 2.6.15, 2.7.1, 2.7.2 och `latest` beter sig likadant)

`PhaseSContractTest` körs i `contract.yml` efter Fas 2 (push: 2.6.13 och 2.7.1; `tandoor-watch`
och manuella körningar även 2.6.15, 2.7.2 och `latest`; `workflow_dispatch` tar nu valfria taggar).
Steget före lägger till en medlem i ett **andra hushåll**; steget fallerar om hushållet inte kan
skapas och sättas, och `EXPECTED` kräver `household.*.present = true`, så "inget hushåll" aldrig kan
passera som "ett annat hushåll". Det viktigaste (allt i FACTS "Fas S"):

- `makenow` är ett heltal (`true` = 0); lager > 0 och *har hemma* i hushållet, ersättningar och
  `ignore_shopping` räknas; ogiltiga värden ignoreras (alla recept), `-1` ger inga; ett recept utan
  ingredienser är alltid "Har allt".
- Platser och poster är **space-breda** (ett annat hushåll ser dem), men makenow och *har hemma*
  följer hushållet. Platsen kräver hushåll; en post kräver enhet och **hela** platsen (som skrivs).
- Loggen: `add` vid skapande, `remove` vid varje mängdändring (även ökning), `move` vid flytt.
- Nyckelord: POST ignorerar `parent` → `move`; `keywords_or` tar med barnen som standard; en
  medlem (även i ett annat hushåll) kan PATCHa någons recept, gästen inte; PATCH ersätter listan.
- `FOOD_ALIAS`: space-bred, ≤ 128 tecken, parsern tillämpar den utan hänsyn till versaler (också en
  streckkod); gästen 403.
- `food/batch_update/` sätter *har hemma* för hushållet; drycken: `steps: []` krävs, bild med PUT.

### Beroenden (Fas S, `gradle/libs.versions.toml`)

| Bibliotek | Version | Används i | Not |
|---|---|---|---|
| `androidx.camera:camera-{core,camera2,lifecycle,view}` (bundle `camerax`) | 1.6.2 (2026-08-26) | `:feature:scan` | 1.7.0 är rc |
| `com.google.mlkit:barcode-scanning` | 17.3.0 | `:feature:scan` | **bundlad** modell (tflite + `libbarhopper_v3.so` per ABI i APK:n), inte `play-services-mlkit-*` |
| `com.google.mlkit:text-recognition` | 16.0.1 | `:feature:scan` | bundlad latinsk modell |
| `com.anthropic:anthropic-java` | 2.75.0 (2026-10-20) | `:core:ai` | Samma beroenden som 2.72.0; drar in Jackson 2.19, `kotlin-reflect`, OpenTelemetry API och OkHttp 4.12 (vår OkHttp 5.5 vinner). Biblioteket har egna R8-regler (`META-INF/proguard/`) |
| `org.jetbrains.kotlin:kotlin-reflect` | = Kotlin (2.4.21) | `:core:ai` | SDK:n vill ha 1.9.0; låst till vår Kotlin |

Publicerade `.sha1` kontrollerades vid hämtningen 2026-10-29 för CameraX-, ML Kit- och SDK-jararna.
`app` utesluter `META-INF/versions/9/module-info.class` och `META-INF/versions/9/OSGI-INF/MANIFEST.MF`
(Jacksons jarar har samma sökväg). `:feature:scan` deklarerar `CAMERA` (frågas i sammanhanget med
förklaring; nekad = systemets bildväljare fungerar ändå) och `android.hardware.camera` som valfri.

**R8 och röktestet:** `:feature:scan` (`engine/ScanEngines.kt`: `BarcodeEngine`, `ReceiptTextEngine`)
och `:core:ai` (`ClaudeFridgeVisionClient`, bunden via Hilt) refererar biblioteken redan i grunden,
så att den minifierade byggen bevisar att R8 klarar dem (`smoke.yml`, "OK (n tests)"). Anropen körs
inte i röktestet; ai-foto-banan prövar Claude-klienten mot en fejkad server i processen.

### APK-storlek

`smoke.yml` skriver nu den minifierade APK:ns storlek i loggen och i körningens sammanfattning.

| Bygge | Före Fas S (main `db4cd6b`) | Med grundens beroenden (`a0b9419`) | Skillnad |
|---|---|---|---|
| `sideloadMinified` (R8, alla fyra ABI, `smoke.yml`) | 7 616 478 B (7,6 MB) | 73 436 724 B (73,4 MB) | +65,8 MB |
| `sideloadDebug` (artefakten `tandem-sideload-debug` i `pr.yml`, zippad) | 20 612 821 B | 65 967 542 B (APK:n själv 178,7 MB) | +45,4 MB |

**Vid 0.6.0:** se "Integration av Fas 4 (0.6.0)". **Vid 0.4.0** (integrationen, `smoke.yml` körning 41002843336): 77 174 745 B (77,2 MB) mot
77 154 264 B på `main` 5628a1d före integrationen och 7 616 478 B före Fas S, alltså +69,6 MB för
hela fasen (licenstexterna och keep-regeln för DTO:erna är ca 20 KB).

**Beslutat 2026-11-07 (ägaren): APK:n behåller alla fyra ABI.** Inga ABI-filter och inga uppdelade
APK:er; en enda fil fungerar på alla telefoner och i röktestets emulator.

Nästan allt är **ML Kits bundlade bibliotek**: de inbyggda biblioteken är 61,5 MB i APK:n
(`libmlkit_google_ocr_pipeline.so` 6,8–11,6 MB och `libbarhopper_v3.so` 3,2–6,1 MB per ABI, för
arm64-v8a, armeabi-v7a, x86 och x86_64; med minSdk 34 lagras de okomprimerade och sidjusterade),
modellerna i `assets/` ca 3 MB. Anthropic-SDK:n (Jackson, `kotlin-reflect`) gör debug-APK:n stor
(osorterade dex-filer) men krymps av R8; resten av ökningen i den minifierade APK:n är ca 4 MB kod.
Bara `arm64-v8a` hade tagit bort ca 35 MB, men beslutet ovan väger tyngre.

**R8:** ML Kit hittar sina komponentregistrarer via manifestets meta-data och skapar dem med en
konstruktor utan argument, som R8 full mode tog bort ("Could not instantiate … NoSuchMethodException
`<init>` []" när ML Kit startade, som röktestets loggkontroll fäller). Sedan granskningen (fix-ui)
startar ML Kit först när en skanner används (`MlKitStartup`), inte i `MlKitInitProvider` vid
varje processtart. `feature/scan/consumer-rules.pro`
behåller den (`-keep class * implements com.google.firebase.components.ComponentRegistrar
{ <init>(); }`). Anthropic-SDK:n och CameraX behövde inga egna regler; `release.yml`:s torrkörning
(R8) och röktestet ("OK (9 tests)") är gröna.

### Fakes (`:core:testing`) och tillfälliga bindningar (`:app`)

`FasSFakes.kt`: `FakePantryRepository`, `FakeStaplesRepository`, `FakeMakeNowRepository`,
`FakeFoodAliasRepository`, `FakeBarcodeLookup`, `FakeDrinkRepository`, `FakeAiSettingsRepository`
(håller nycklarna bara för testernas påståenden), `FakeFridgeVision` och `SamplePantry`
(körningsdag 2026-10-29, syntetiska koder). `FasSFakesTest` prövar dem; `FridgeVisionTest` i
`:core:ai` prövar valet av tjänst, att nyckeln aldrig syns i `toString` och tolkningen av svaret.

`app/.../di/TemporaryFasSModule.kt` binder tomma stand-ins (`NotBuilt…`, varje skrivning ger
`tandem.fas-s.not-built-yet`) i fyra moduler: `TemporaryFasSPantryModule`,
`TemporaryFasSScanModule`, `TemporaryFasSDrinkModule`, `TemporaryFasSAiModule` (även en
`AiKeyStore` som inte sparar något). Fakes i `core:testing` kan inte användas i en main-konfiguration
(checkModuleGraph regel 4). Varje bana tar bort sin modul i samma commit som den binder den riktiga.

### Vem bygger vad

| Bana | Bygger på | Levererar (tar bort) |
|---|---|---|
| hemma-data (`:core:sync`, `:core:network`) | `PantryRepository`, `StaplesRepository`, `MakeNowRepository`, `PantryDao`, `StapleDao`, `MakeNowDao`, `food.substitute_*`, outbox `inventory_location`, `inventory_entry`, `BATCH_ON_HAND`, `MissingIngredients`, `UseUpRanking` | DTO:er och tjänster för `inventory-*` och `makenow` (egna filer, rader i `DtoFixturesTest` mot `fas-s/`), synk av platser/poster (hushållsfiltret), makenow i tre anrop med RateLimiter, Packa upp ur dagens avbockade poster, basvaror i batch, demoinnehåll; `TemporaryFasSPantryModule` |
| hemma-ui (`:feature:pantry`, `:feature:home`, `:feature:shopping`, `:feature:shell`) | nycklarna ovan, `MakeNowState`, `ExpiryChoice`, `RecipeShoppingSheet` med förval | Hemma (två kolumner på surfplatta), plats, post, "Slut"/"−1", Packa upp, Kan laga nu med filter och Överraska mig, "Lägg det som saknas på listan", basvarorna, ingångarna (Mer, Idag, Handla), "Tog något slut?" efter "Klart!", referensbilder |
| skanning (`:feature:scan`, `:core:sync`, `:core:network`) | `ScanReviewItem`, `FoodAliasRepository`, `BarcodeLookup`, `FoodAliasDao`, `BarcodeProductDao`, outbox `food_alias`, `ReceiptLineFilter`, `BarcodeEngine`, `ReceiptTextEngine` | CameraX-skanner med behörighet i sammanhanget och bildväljaren, Open Food Facts-klienten (egen OkHttp), kvittoheuristiken, granskningslistan (gemensam för alla tre), inlärning som `FOOD_ALIAS`; `TemporaryFasSScanModule` |
| drycker (`:feature:recipes`, `:core:sync`) | `DrinkRepository`, `DrinkKeywords`, `DrinkDraftDao`, outbox `keyword`, `drink`, `RECIPE_IMAGE`, `RECIPE_KEYWORDS` + `RecipeKeywordFields` | Drycker, en dryck, kopplingsväljaren, "Ny dryck", "Passar med"/"Passar till" i receptvyn, dryckesförslag i Idag och Veckan, Systembolaget-länken (valfri); `TemporaryFasSDrinkModule` |
| ai-foto (`:core:ai`, `:core:datastore`, `:feature:scan`) | `AiSettingsRepository`, `AiKeyStore`, `FridgeVision`, `ClaudeFridgeVisionClient`, `FridgePrompt` | Inställningar → AI (lösenordsfält, varningen om att AI:n kan ha fel), `EncryptedAiKeyStore`, Gemini- och OpenAI-klienterna, skalning till 1600 px, foto av kylen → granskningslistan, tester mot fejkade servrar; `TemporaryFasSAiModule` |
| rester (`:core:sync`, `:smoke`, `:feature:shell`) | Fas 2:s rester (plan §10 Fas S) | dubbel synk när ett konto läggs till, röktest för hushållsvarningen och "Delad med", rensning av `id_mapping`, bottenark som fönster i skärmbildstester; till sist bort med `PlaceholderPage` |
<!-- /Fas S kontrakt -->

<!-- Fas 3 kontrakt -->
## Fas 3 – kontrakt (0.5.0 "Skapa och fånga")

Grunden för Fas 3 (plan §8.9, ROADMAP "Fas 3": skapa och redigera recept i appen, import, widgets,
dra och släpp) lades 2026-11-03 tillsammans med det första delsteget, **receptredigeraren**
(redigerare-banan, #22). Samma regler som Fas 2 och S: main-safe gränssnitt i `:core:data`, rena
typer i `:core:model`, offline först genom outboxen, en demoväg utan nät, gäster nekas före
lagring. Fakta om servern: `api-schema/fixtures/2.6.13/FACTS.md` "Fas 3" (`Phase3ContractTest`,
se "Fas 3 – fakta" nedan). **Inget nytt Room-schema**: ett recept som skapas i appen bor i
recepttabellerna under ett tillfälligt (negativt) `server_id`, och en ändring som väntar bär hela
receptet i sin outbox-rad.

### Rena typer (`:core:model`)

| Paket | Typer |
|---|---|
| `model.recipe` | `RecipeDraft` (namn, beskrivning, portioner, portionstext, aktiv tid, väntetid, källa, nyckelord, steg, nytt foto `imageUri`, privat; `normalized()` trimmar, slänger tomma steg och rader, `from(recipe)`), `DraftKeyword(id?, name)` (id när enheten känner nyckelordet), `DraftStep(id?, name, instruction, timeMinutes, ingredients, showAsHeader, showIngredientsTable)`, `DraftIngredient(id?, amount, unit, food, note, isHeader, noAmount)` (enhet och livsmedel som **namn**), `RecipeEditStatus` NONE/QUEUED/CONFLICT/FAILED |
| `model.account` | `SpacePermissions.canEditRecipes` (= inte gäst) |
| `model.diagnostics` | `OutboxKind.RECIPE_EDIT` ("Receptändringar" i Diagnostik) |

### Gränssnitt (`:core:data`) och vem som implementerar

| Gränssnitt | Bana | Innehåll |
|---|---|---|
| `recipe.RecipeEditRepository` | redigerare (`:core:sync`) | `observeUnits` (enhetsförslagen), `observeDraft(id)` (redigerarens utgångspunkt: en ändring som hållits tillbaka av en konflikt, annars den lagrade kopian; null = inte lagrad), `observeEditStatus(id)`, `createRecipe(draft): Outcome<Long>` (negativt id tills servern svarat), `updateRecipe(id, draft)`, `deleteRecipe(id)`, `discardEdit(id)`; `RecipeEditProblem` NAME_EMPTY/UNKNOWN_RECIPE/PHOTO_UNREADABLE/CONFLICT |

`RecipeService` (`:core:network`) får `updateRecipe` (`PATCH /api/recipe/{id}/`, hela receptet)
och `deleteRecipe` (`DELETE /api/recipe/{id}/`); `POST /api/recipe/` är dryckernas
`DrinkService.createRecipe`. `used-endpoints.txt` listar `DELETE /api/recipe/{id}/`.

### Navigering

| Modul | Nyckel | Route |
|---|---|---|
| `:feature:recipes` | `RecipeEditorKey(recipeId?)` (`@Serializable`, `FullScreenDestination`; null = nytt recept; också ett tillfälligt negativt id), `DrinkKeysTest` | `editor/RecipeEditorRoutes.kt` `RecipeEditorRoute(key, onSaved(recipeId, isNew), onBack)` |

Skalet (`ShellFeatures.RecipeEditor`, `entry<RecipeEditorKey>`): ett nytt recept öppnar sin
receptvy i redigerarens ställe (`replace = { it is RecipeEditorKey }`), en ändring går tillbaka
till receptvyn. `ShellFeatures.Recipes` får `onCreateRecipe` (FAB "Nytt recept" i receptlistan,
inte för gäster), `ShellFeatures.RecipeDetail` får `onEdit` och `onDeleted` (också för
`DrinkDetailKey`: en dryck är ett recept).

### Outboxen (Fas 3)

Ny entitet **`recipe_edit`** (`OutboxEntities.RECIPE_EDIT`), skild från `recipe` (vars rader är
nyckelordsväxlingarna och loggarna), så att varje entitet har **en** avsändare och ett recepts
"Vill laga" aldrig väntar på en redigering. `IdRewriteDao.nextLocalId(RECIPE_EDIT)` ger ett id
under `MIN(recipe_overview.server_id)`; `completeCreate` (`rewriteRecipeCreate`) tar bort raderna
under det tillfälliga id:t (avsändaren lagrade svaret under server-id:t), flyttar pin, valda
portioner och senast visad, släpper osända visningsloggar, ger övriga `recipe`-rader (Klart!, Vill
laga, parningar) server-id:t (loggens payload med) och skriver om `meal_plan.recipe_id`,
`cook_log.recipe_id`, `recipe_book_entry.recipe_id`, `shopping_list_recipe.recipe_id` och
`shopping_entry.recipe_id`. `OutboxDao.deleteUnsentObjects`
tar bort ett aldrig skickat recepts rader. `RecipeDao.getProtectedRecipeIds` skyddar recept med
negativt id och recept med en osänd `recipe_edit`-rad (inte FAILED) från indexets radering, och
`getIdsWithUnsentEdits` håller `applyIndex`, `upsertOverviews` och `DetailFetcher` från att skriva
över den lokala kopian innan ändringen gått ut (`force` för avsändarna).

| op | entitet | Anrop | Payload / `base_snapshot` | Särskilt (FACTS "Fas 3") |
|---|---|---|---|---|
| CREATE | `recipe_edit` | `POST /api/recipe/` | **hela receptet** som webben skickar det: `{name, description, servings, servings_text, working_time, waiting_time, source_url, private, internal: true, keywords: [{id, name} \| {name}], steps: [{name, instruction, time, order, show_as_header, show_ingredients_table, ingredients: [{food: {name} \| null, unit: {name} \| null, amount, note, order, is_header, no_amount}]}]}`; `local_id` = tillfälligt id | livsmedel, enheter och nyckelord på namn (återanvänds utan hänsyn till versaler); ett känt nyckelord `{id, name}` (bara `{id}` ger 400; ett annat namn döper om, så avsändaren tar serverns namn före PATCH); `steps` krävs; svaret lagras som detalj; ett nytt försök letar först efter ett förlorat svar (markör `recipe_posted:<id>` i `sync_state`, som drycker) |
| PATCH | `recipe_edit` | `PATCH /api/recipe/{id}/` | samma kropp, steg och ingredienser **med sina `id`**; `base_snapshot {"updated_at": <kopian som redigerades>}` | läses färskt först: annat `updated_at` ⇒ **inte skickad**, serverns version lagras, raden FAILED med `tandem.recipe.conflict` (`RecipeEditStatus.CONFLICT`); steg/rader med id uppdateras på plats, utan id skapas, utelämnade raderas (drf-writable-nested); PATCH efter CREATE slås ihop i CREATE (`OutboxMerge`); 404 raderar lokalt |
| DELETE | `recipe_edit` | `DELETE /api/recipe/{id}/` | – | 204; 404 släpps; DELETE efter oförsökt CREATE tar bort allt |
| RECIPE_IMAGE | `recipe_edit` | `PUT /api/recipe/{id}/image/` | `{"file": <app-privat kopia>}` (dryckernas `DrinkImageStore`), `depends_on` CREATE för ett nytt recept | som dryckernas |

`OutboxSender` räknar `tandem.recipe.conflict` som en avvisning (FAILED, aldrig nytt försök av
sig själv), `ErrorCodes` ger koden, `OutboxHealth` visar `OutboxProblem.CONFLICT`.

### Fas 3 – fakta

`Phase3ContractTest` körs i `contract.yml` efter Fas S (push: 2.6.13 och 2.7.1), spelar in till
`fas3/` och kräver (`EXPECTED`): POST med hela receptet → 201 med id på varje steg och ingrediens,
livsmedel och enheter på namn, rubrikrad och `no_amount`, ett nyckelord som bara `{id}` → 400,
som `{id, name}` behåller det namnet; PATCH med hela receptet → 200, stegets och ingrediensernas id kvar, utelämnat steg och
utelämnade rader raderade, nytt steg och ny rad får id, livsmedlet på namn återanvänds (samma id),
`updated_at` flyttas; medlemmen får 200, gästen 403 på PATCH och DELETE; DELETE 204, sedan 404.
Fixturerna i `api-schema/fixtures/<version>/fas3/` är incheckade från körningen 2026-11-03 (båda
versionerna gröna, inga avvikelser), FACTS "Fas 3" sammanfattar dem.

### Fakes (`:core:testing`)

`FakeRecipeEditRepository.kt`: `FakeRecipeEditRepository` (utgångspunkterna ur `SampleRecipes`, `created`,
`updated`, `deleted`, `discarded`, `statuses`, `readOnly`, `failure`); `SampleRecipes.units`.

### Vem bygger vad

| Bana | Bygger på | Levererar |
|---|---|---|
| redigerare (`:core:sync`, `:feature:recipes`, `:feature:shell`) | `RecipeDraft`, `RecipeEditRepository`, outbox `recipe_edit`, `RecipeEditorKey` | `OfflineFirstRecipeEditRepository`, `RecipeEditOutboxHandler`, redigeraren, "Redigera"/"Ta bort" i receptvyn, FAB "Nytt recept", referensbilder (se "Receptredigeraren") |
| import (senare) | – | dela länk/text, Tandoors AI-import |
| widgets (senare) | – | hemskärmswidgets, snabbinställning, genvägar |
<!-- /Fas 3 kontrakt -->

<!-- Fas 3 redigerare -->
## Receptredigeraren (`:feature:recipes`, `:core:sync`, Fas 3, redigerare)

Skapa och redigera recept i appen (#22, plan §8.9; Stitch-skissen `redigera_recept_kr_mig_svamppasta`)
mot `RecipeEditRepository` i "Fas 3 – kontrakt".

**Datasidan** (`core/sync/.../recipeedit/`): `RecipeEditPayloads` bygger kroppen (`encode`),
läser tillbaka den (`decode`, redigeraren öppnar en kvarhållen ändring), bygger `Recipe`-modellen
som enheten lagrar tills servern svarat (`toRecipe`: stegens och ingrediensernas id behålls, nya
får negativa, livsmedel och enheter slås upp på namn i `food`/`unit` så livsmedelsfiltret och Kan
laga nu ser dem, bild, betyg och kokstatistik behålls; ett okänt nyckelord får ett stabilt negativt
id, `DrinkIndex.pendingKeywordId`). `OfflineFirstRecipeEditRepository`: `createRecipe` skriver
receptet med `replaceDetail` under `nextLocalId(RECIPE_EDIT)` (rå JSON = kroppen) och köar CREATE
(+ `RECIPE_IMAGE` efter kopiering i `DrinkImageStore`); `updateRecipe` byter ut kopian direkt och
köar PATCH med `base_snapshot` (en kvarhållen konflikt för samma recept slängs först; ett recept
som inte skickats får sin PATCH ihopslagen i CREATE); `deleteRecipe` tar bort lokalt med
`deleteRecipes` (osända bildkopior raderas) och köar DELETE; `discardEdit` tar bort FAILED-rader.
Demoläget skriver demodatabasen (id från 2000). `observeDraft`/`observeEditStatus` läser outboxen
(`observeAll`) och löser ett tillfälligt id med `IdRewriteDao.current`; `OfflineFirstRecipeRepository`
gör detsamma, så en öppen receptvy med tillfälligt id ser receptet efter svaret.
`RecipeEditOutboxHandler`: se tabellen i kontraktet. `DetailFetcher.store(force)`.

**Skärmen** (`feature/recipes/.../editor/`, helskärm, samma mönster som Ny dryck):

| Del | Fil | Innehåll |
|---|---|---|
| ViewModel | `RecipeEditorViewModel.kt`, `RecipeEditorUiState.kt`, `SavedDraft.kt` | utkastet ligger i `SavedStateHandle` som JSON (`SavedDraft`, core:model har inga serialiseringsannotationer) från start, så ett halvskrivet recept överlever processdöd; ett lagrat recept läses en gång ur `observeDraft` (`unknownRecipe` när det inte finns på enheten); mängdfält som text (`amountTexts`) tills de tolkas; "Ny ingrediens" tolkar text med `LocalIngredientParser` och de lagrade enheterna; `keptEdit` efter konflikt med "Börja om från webbens version" (`discardEdit`); `Saved(text, name, recipeId, isNew)` |
| Skärm | `RecipeEditorScreen.kt` | Grundinformation (namn, beskrivning, foto som i Ny dryck, portioner med −/+, portionstext, aktiv tid, väntetid, källa), Nyckelord (chips med ta bort, fält + förslag ur de lagrade), Steg (kort per steg: flytta upp/ned, ta bort, namn, minuter, ingrediensrader med mängd/enhet (meny med enheterna)/livsmedel, anteckning, "Utan mängd", flytta, ta bort; rubrikrad; snabbfält; instruktion flerradig), "Lägg till steg"; "Spara receptet" fast nedanför; varje ikonknapp säger vilket steg och vilken rad |
| Route | `RecipeEditorRoutes.kt` | kamera och bildväljare som Ny dryck (samma `DrinkCameraFiles`, originalen raderas), toast vid sparat, `onSaved(recipeId, isNew)` |
| Receptvyn | `RecipeEditActionsViewModel.kt`, `RecipeDetailScreen` `RecipeEditControls` | "Redigera" och "Ta bort" (bekräftas i dialog) i menyn för medlemmar; "Dina ändringar skickas när du har nät" (QUEUED), "Ändrad på två ställen" med "Öppna min ändring"/"Släng min ändring" (CONFLICT), "Ändringen skickades inte" (FAILED). `RecipeDetailViewModel` är oförändrad |
| Listan | `RecipeListScreen` `onCreateRecipe` | FAB "Nytt recept" (inte för gäster) |

**Tester:** `RecipeEditRepositoryTest` (`:core:sync`, mot `FakeRecipeEditTandoor` i 2.6.13- och
2.7.1-form: skapat offline och i listan direkt, POST med livsmedel på namn, tillfälligt id
omskrivet och en öppen skärm hittar receptet; PATCH med steg-id, utelämnat steg raderat, en synk
under tiden skriver inte över; konflikt hållen tillbaka, serverns version visas, ändringen kvar och
kan slängas eller sparas igen; ändring av oskickat recept slås ihop i CREATE; radering (också av
ett redan raderat och ett oskickat recept); foto efter receptet; gäst; demoläge),
`RecipeEditorViewModelTest`, `RecipeEditorScreenshotTest` och `RecipeEditorAccessibilityTest`
(`RecipeEditorShot`: nytt tomt, utan namn, redigering på telefon/hög telefon/liggande/surfplatta,
mörkt, teckenstorlek 2, kvarhållen ändring, gäst, laddar, okänt recept) med referensbilder under
`feature/recipes/src/test/screenshots/editor/`, `DrinkKeysTest` (nyckeln). Ikonerna `Edit`,
`ArrowUpward`, `ArrowDownward` i `core:designsystem` `icon/TandemIconsEditor.kt`.

**Kvar till senare:** dra och släpp (bild tas bort sedan 0.6.0; flaggorna, delrecept, stegfiler och
egna näringsvärden sedan 0.6.0, se "Redigeraren som webben").
<!-- /Fas 3 redigerare -->

<!-- Fas 3 import -->
## Importera recept (`:feature:recipes`, `:core:sync`, `:core:network`, Fas 3, import)

Dela en länk eller text till appen, eller fotografera ett recept eller välj en PDF som Tandoors
AI-import tolkar (ROADMAP "Fas 3", plan §8.9). **Tolkningen sker på servern** (Tandoors egen
skrapare och sajtpluginer för länkar och text, utrymmets AI-leverantör för foton och PDF), så
importen är ett onlineanrop och ingen outbox-rad. Svaret blir ett `RecipeDraft` som öppnas i
receptredigeraren som ett nytt recept, där användaren granskar och sparar det som vilket recept
som helst (offline först genom `RecipeEditRepository.createRecipe`). Inget sparas förrän då.

### Kontraktet

| Lager | Innehåll |
|---|---|
| `:core:model` `recipe.RecipeImport` | `RecipeImportResult(draft, imageUrls, duplicates)`, `ImportDuplicate(id, name)`, `RecipeImportSource` (`Link(url)`, `Text(text)`, `File(bytes, mimeType, fileName)`); `RecipeDraft.imageUrl` (bilden från källan, laddas ned av servern) |
| `:core:data` `recipe.RecipeImportRepository` | `observeAiImportAvailable()` (utrymmet har en AI-leverantör, `ServerFeature.AI_IMPORT`; aldrig i demo), `import(source): Outcome<RecipeImportResult>`; `RecipeImportProblem` EMPTY_INPUT/NOTHING_FOUND/AI_UNAVAILABLE/FILE_TOO_LARGE (10 MB)/DEMO_MODE; gäster får `DataProblem.READ_ONLY` |
| `:core:network` `api.RecipeImportService`, `dto/ImportDtos.kt` | `POST /api/recipe-from-source/` `{url}` \| `{data}` → `RecipeFromSourceResponse` (`recipe`, `images`, `error`, `msg`, `duplicates`); `POST /api/ai-import/` multipart `ai_provider_id`, `file`, `text`; `PUT /api/recipe/{id}/image/` multipart `image_url` (`setImageUrl`). `used-endpoints.txt` listar de två nya |
| `:core:sync` `recipeimport/` | `RemoteRecipeImportRepository` (länkar som förgrundsanrop via `RemoteCaller.call(confirmForbidden)`, aldrig omförsök: ett AI-anrop kostar krediter; 400/500 från `recipe-from-source` = `NOTHING_FOUND`; leverantören läses färskt ur `space/current` `ai_default_provider.id`; 400/500 från AI-importen = `AI_UNAVAILABLE`), **`TextRecipeParser`** (en text tolkas **på enheten**: servern svarar 500 för ren text, FACTS "Fas 3 e"; första raden = namnet, "4 portioner", rader som `LocalIngredientParser` läser med mängd eller enhet eller korta rader under "Ingredienser" = ingredienser, rubriker "Ingredienser"/"Gör så här" byter avsnitt, stycken och numrerade rader = steg; fungerar offline och i demo), `RecipeImportMapper` (livsmedel och enheter på namn, en rad utan livsmedel behåller `original_text` som anteckning, `amount` 0 = utan mängd, nyckelord med `import_keyword: false` utelämnas, bilden = `image_url` annars första i `images`, dubbletter) |
| `:core:sync` `recipeedit/` | `RECIPE_IMAGE` med payload `{"image_url"}`: avsändaren skickar `image_url` i stället för filen (`imageFromWeb`); 400 och 404 släpps (receptet står utan bild). Repositoryt köar den efter CREATE/PATCH när utkastet har `imageUrl` och inget eget foto |
| `:core:testing` | `FakeRecipeImportRepository`, `SampleImports.pancakes` |

### Skärmen och vägen in

| Del | Fil | Innehåll |
|---|---|---|
| Nyckel | `navigation/RecipeImportKey.kt` (`sharedText`, `sharedFileUri`, `sharedMimeType`), `RecipeEditorKey.importedDraft` (redigerarens `SavedDraft`-JSON) | `DrinkKeysTest` |
| ViewModel | `recipeimport/RecipeImportViewModel.kt`, `RecipeImportUiState.kt` | inmatningen i `SavedStateHandle` (det delade förifyllt), `sourceOf`: en ren länk eller den första länken i en kort text (< 400 tecken, "Pannkakor https://…" från en webbläsare) skickas som länk, annars som text; en länks eller texts resultat hålls i minnet (görs om efter processdöd), ett AI-svar lagras (se "Fas 4 komplettering 3"); `ChooseImage` byter bild bland källans; `OpenEditor` → `SavedDraft.encode`; varje `RecipeImportProblem` har sin text, övriga fel visas med `toErrorText` |
| Skärm | `RecipeImportScreen.kt` | fält "Länk eller text" + "Hämta receptet"; "Foto eller PDF" med "Ta foto"/"Välj bild eller PDF" när AI finns, annars en förklaring; laddning; resultatkort (bild, namn, steg · ingredienser · min, nyckelord, beskrivning), varning för dubblett, bildval (markerad med kant, `selected`-semantik, "Bild 1 av 2"), "Öppna i redigeraren" fast nedanför; demo-kort och gästbanner |
| Route | `RecipeImportRoutes.kt`, `ImportFiles.kt` | kameran som Ny dryck (`DrinkCameraFiles`, originalet raderas efter läsning), `OpenDocument` för bild/PDF; filer läses på IO-tråden: bilder avkodas med EXIF-rotation och skalas till högst 1600 px, JPEG 85 utan metadata; PDF som den är; en delad fil läses en gång (`SharedFileTaken`) |
| Listan | `RecipeListScreen` `onImportRecipe` | länkikonen "Importera recept" i verktygsraden (inte för gäster) |
| Skalet | `ShellFeatures.RecipeImport`, `entry<RecipeImportKey>`, `ShellNavigationState.openImport`, `ShareImportRequest` | ett godkänt resultat öppnar `RecipeEditorKey(importedDraft)` i importens ställe; en delning öppnar importen på Recept-fliken (ersätter en öppen import) |
| Appen | manifestet (`ACTION_SEND` text/plain, image/*, application/pdf), `navigation/ImportLaunch.kt`, `MainActivity.openImportFrom`, `AppViewModel.onImportShared` (sparat tills skalet öppnat det, som timerbegäran) | texten begränsas till 20 000 tecken, en ström måste vara `content://`; läsrätten gäller aktiviteten, så importskärmen läser filen direkt |

**Tester:** `RecipeImportRepositoryTest` (`:core:sync`, mot `FakeRecipeImportTandoor` i 2.6.13- och
2.7.1-form: länk och text → utkast med livsmedel, enheter, bild, dubbletter; sida utan recept;
foto till AI-importen med utrymmets leverantör, utan leverantör nekas; det importerade utkastet
sparat genom redigeraren POSTas och får sin bild från webben; gäst och demo),
`RecipeImportViewModelTest`, `RecipeImportScreenshotTest` och `RecipeImportAccessibilityTest`
(`RecipeImportShot`: formulär med/utan AI, demo, gäst, laddning, resultat på telefon/mörkt/
teckenstorlek 2/surfplatta, sida utan recept, offline) med referensbilder under
`feature/recipes/src/test/screenshots/import/`, `ImportLaunchTest` och `AppViewModelTest` (appen).

**Fakta (FACTS "Fas 3 e–f", båda versionerna, 2026-11-03):** en JSON-LD-sida → 200 med receptet
(gemena nyckelord, `duplicates` bara på källa), ren text → 500, oåtkomlig länk → 400, tom kropp →
400, gäst → 403, AI-import utan leverantör → 500, `image_url` som inte kan hämtas → 200 med
`image: null`.

**Kvar till senare:** AI-importen är bara prövad mot en server utan leverantör (kontraktstestet
spelar in avslaget); formatet på `POST /api/ai-import/` med en riktig leverantör verifieras av
den första användaren med AI i Tandoor. Bookmarklet-import, import av flera recept ur en PDF,
Tandoors "import_keyword"-val i appen (nyckelorden tas som servern föreslår dem).
<!-- /Fas 3 import -->

<!-- Fas 3 widgets -->
## Widgets, snabbinställning och genvägar (`:feature:widgets`, `:core:ui`, Fas 3, widgets)

Hemskärmswidgets, en snabbinställningsruta och genvägar på appikonen (ROADMAP "Fas 3", plan §8.9).
Allt utanför skalet öppnar appen på samma sätt: `core:ui` `navigation/AppOpenIntents` bygger
intenten `casa.moller.tandem.action.OPEN` med ett **destinationsnamn** (`shopping`, `week`,
`recipes`, `import`, `scan`, `recipe:<id>`; `data = tandem-open://<namn>` så att PendingIntents
skiljer sig åt). Appen (`navigation/OpenLaunch.kt`, `MainActivity.openFrom`) gör namnet till
skalets `ShellOpenRequest` (`Tab`, `Recipe`, `Import`, `BarcodeScan`), `AppViewModel.onOpenRequested`
sparar det tills skalet visats (som timer- och delningsbegäran) och `ShellNavigationState.open`
väljer fliken eller öppnar skärmen (ett okänt namn öppnar bara appen). `MainActivity` är exporterad:
namnet är bara ett namn och ett recept-id prövas där det används.

| Del | Fil | Innehåll |
|---|---|---|
| Modul | `feature/widgets/` (`tandem.android.feature` + Glance 1.2) | läser bara `core:data` genom en Hilt-`@EntryPoint` (`WidgetEntryPoint`: `ShoppingRepository`, `HomeRepository`, `SessionRepository`), eftersom widgets och tjänster skapas av systemet |
| Tillstånd | `WidgetStates.kt` | `ShoppingWidgetState.of(entries, now, signedIn)` (öppna rader i listordning, högst 12, "N kvar", raden som "2 dl grädde"), `TonightWidgetState.of(upcoming, signedIn)` (dagens måltider i måltidstypsordning, högst 4); rena värden, testade utan Glance |
| Inköpslistan | `ShoppingListWidget.kt` | `ShoppingListWidgetReceiver`/`ShoppingListWidget` (`SizeMode.Exact`): rubrik "Handla" med "N kvar" (öppnar Handla), raderna i en `LazyColumn`, minst 48 dp genom padding så att texten kan växa (Glance saknar `heightIn`); ett tryck på en rad bockar av den (`CheckEntryAction`: `ShoppingRepository.setChecked`, genom outboxen, också offline) och ritar om; gäster får rader utan ikon och avbockning; "Inget på listan", "Öppna Tandem och logga in". `feature/widgets/consumer-rules.pro` behåller `ActionCallback`-konstruktorn (Glance skapar den med reflektion; R8 full mode tog bort den), `smoke.yml` kontrollerar det i mappningen |
| I dag | `TonightWidget.kt` | dagens måltider med måltidstyp i en `LazyColumn`; ett tryck startar kokläget (`cook:<id>`, skalets "Laga"), rubriken och det tomma läget Veckan; "Inget planerat i dag. Tryck för att planera."; under 100 dp hög utan rubrik |
| Veckans matsedel (efter 0.10.0) | `WeekWidget.kt` | `WeekWidgetState.of(week, signedIn, locked)`: de 7 dagarna från i dag (`CalendarDays.observeToday()` → `MealPlanRepository.observeWeek(i dag)`, alltså den lagrade matsedeln, också offline), varje dag med rubrik ("I dag", "I morgon", "Onsdag 10 dec.") och måltiderna i måltidstypsordning som "Middag  Krämig svamppasta"; utan titel och recept anteckningens första rad utan "Påminn:"-raden. Under 180 dp hög bara i dag och i morgon (`lines(wholeWeek)`), under 100 dp utan rubrik. Tryck på en måltid med recept öppnar receptet (`recipe:<id>`), en dag, "Inget planerat" och en måltid utan recept öppnar Veckan på dagen (`week:<datum>`), rubriken Veckan. Alla rader i `LazyColumn` (en Glance-`Column` har högst 10 barn) med egna id:n per dag och rad, så en måltid över flera dagar står på varje dag. Förhandsbild i widgetväljaren: `previewLayout` `layout/widget_week_preview.xml` (RemoteViews, systemets färger, mörk i `values-night`) |
| Uppdatering | `WidgetUpdater` (startas av `TandemApplication`), `MidnightRedraw`; widgetarna själva | en körande Glance-session uppdateras bara av det som följs i kompositionen (`update`/`updateAll` kör inte `provideGlance` igen), så båda widgetarna läser första värdet och samlar sedan flödet i `provideContent`. `WidgetUpdater` följer `WidgetData.shopping`/`tonight`/`week` (400 ms debounce) och kör `updateAll` för att starta en session när ingen går; "I dag" och "Veckans matsedel" också vid varje processtart (första värdet kan vara en ny dag). `MidnightRedraw`: ett oexakt, icke väckande larm strax efter midnatt medan en "I dag"- eller "Veckans matsedel"-widget finns (tas bort först när den sista av dem tas bort) (`updatePeriodMillis = 0`, ingen behörighet) |
| Snabbinställning | `ShoppingTileService` | rutan "Handla": undertexten "N kvar"/"Inget på listan"/"Öppna Tandem och logga in" läses när rutan visas; ett tryck öppnar inköpslistan (`startActivityAndCollapse`). Ändrar inget |
| Genvägar | `AppShortcuts.install(context, recent)` (`WidgetUpdater`: vid varje start och när kokloggen ändras) | dynamiska genvägar (`ShortcutManagerCompat`) Ny vara (`add-item`: Handla med tilläggspanelen), Veckan, Importera recept, de två senast lagade recepten, Handla, Skanna streckkod, i den ordningen eftersom startskärmen visar de första; dynamiska för att följa språket och flavourns paket (en statisk `shortcuts.xml` kräver ett fast målpaket, dev-flavourn har ett annat) |
| Manifest | `feature/widgets/src/main/AndroidManifest.xml`, `res/xml/widget_*_info.xml` | receivers (exporterade, `APPWIDGET_UPDATE`), rutan med `BIND_QUICK_SETTINGS_TILE`; 3×2 respektive 3×1 celler, storleksbara, `glance_default_loading_layout` som första layout |

**Tester:** `WidgetStatesTest`, `WidgetSessionTest` (Glances testbibliotek: en körande session följer
sitt flöde), `WeekWidgetStateTest` och `WeekWidgetSessionTest` (Veckans matsedel), `MidnightRedrawTest`, `AppShortcutsTest` (`:feature:widgets`), `OpenLaunchTest` och
`AppViewModelTest` (appen), `ShellNavigationStateTest.anOpenRequestSelectsTheTabOrOpensTheScreen` (skalet).
Widgetarnas utseende prövas inte med skärmbilder (Glance ritar RemoteViews; röktestet installerar
appen med dem, och kontrollerar i R8-mappningen att avbockningens konstruktor finns kvar).

**Kvar till senare:** en widget för timers, konfigurerbar lista (listval) i inköpswidgeten,
förhandsbilder i widgetväljaren, en "Lägg till vara"-ruta.
<!-- /Fas 3 widgets -->

<!-- Fas 3 matsedel -->
## Dra och släpp i matsedeln och näringsvärden (`:feature:mealplan`, `:feature:recipes`, `:core:database`, Fas 3)

**Dra och släpp** (ROADMAP "Fas 3", plan 6.2 "Lång tryckning → flytta; dra och släpp i Fas 3"):
`feature/mealplan/ui/MealDragAndDrop.kt`. Ett kort i agendan och en ruta i surfplattans rutnät
är dragkällor (`Modifier.mealDragSource`: Composes `dragAndDropSource`, lång tryckning lyfter
måltiden, systemet ritar skuggan; överföringen bär bara måltidens id under den egna MIME-typen
`application/x-tandem-meal`, så inget från andra appar tas emot och inget av vårt hamnar hos dem).
En dag i agendan (`DaySection`) och en cell i rutnätet (`GridCell`) är mål (`Modifier.mealDropTarget`,
markerade med en ram medan måltiden hålls över dem): agendan släpper på dagen (måltidstypen
behålls), rutnätet på dag **och** måltidstyp. `WeekAction.DropMeal(mealId, date, mealTypeId?)` →
`WeekViewModel.dropMeal` → samma `moveMeal` som "Flytta"-arket (längden behålls, "Flyttad till …"
med Ångra, inget för gäster, inget när måltiden släpps där den redan ligger). Arket finns kvar via
menyn "Flytta", TalkBacks egna åtgärd och semantikens långtryckning (`onLongClick` i semantics, så
`WeekScreenTest.aLongPressOnAMealMovesIt` och TalkBack fungerar som förut); den fysiska
långtryckningen drar. `combinedClickable` är utbytt mot `clickable` + semantik.

**Näringsvärden** (ROADMAP "Fas 3"; plan 3.2 "properties först, legacy nutrition som reserv"):
`core:model` `Recipe.nutritionValues: List<NutritionValue(name, amount, unit)>` **per portion**,
fyllt av `core:database` `mapper/RecipeNutrition.valuesOf(rawJson, servings)` ur den lagrade råa
JSON:en (inget schemabyte): receptets egna `properties` (`property_amount`, `property_type.name/unit`;
Tandoors egenskapsredigerare anger dem per portion) när de finns, annars `food_properties`
(`total_value` per recept, summan över livsmedlen, delat med `servings`; 0 utan `missing_value`
utelämnas, `missing_value` visas ändå som på webben). Receptvyn visar avsnittet "Näringsvärden –
Per portion" efter ingredienserna (`RecipeDetailUiState.nutrition: List<NutritionRow>`, talet i
användarens talstil via `ServingsText.number`); värdena följer **inte** portionsväljaren. Den
gamla `nutrition`-strukturen (kalorier m.m.) visas inte (`NutritionPresence.LEGACY` är kvar som
markör). `SampleRecipes.MushroomPasta` har värden, så receptvyns referensbilder visar avsnittet.
Formerna och summorna är inspelade från en riktig server (`Phase4NutritionContractTest`, FACTS "Fas
4 – näringsvärden"); att receptets egna `properties` är per portion följer Tandoors webb ("per
serving"), det syns inte i API:t.

**Tester:** `WeekViewModelTest.aDroppedMealMovesAtOnceAndCanBeUndone` (+ gäst), `RecipeNutritionTest`
(`:core:database`), `RecipeNutritionFixtureTest` (`:core:sync`, fem inspelade recept), receptvyns referensbilder (`detail_*`, omspelade).

**Kvar till senare:** dra mellan veckor. Näringsvärden redigeras sedan 0.6.0 ("Redigeraren som webben").
<!-- /Fas 3 matsedel -->

<!-- Fas 4 redigeraren som webben -->
## Redigeraren som webben (#22, beslut B9, Fas 4)

Komplettering av 0.6.0: det som återstod av webbens receptredigerare, efter att fullständighetskontrollen
fann att B9 ("lika komplett som webben") inte var uppfyllt. Fakta i `Phase4EditorContractTest` (FACTS
"Fas 4: receptredigeraren"), inspelningar i `fas4/editor/`, samma på 2.6.13 och 2.7.1.

| Del | Var | Beteende |
|---|---|---|
| **Flaggor** | `RecipeEditorOptions.kt` `StepOptions`, `EditorSwitch`; `SetPrivate`, `SetStepShowAsHeader`, `SetStepShowIngredients` | fälten fanns i utkastet och PATCH-kroppen, nu med reglage. Varje rad är en TalkBack-post som nämner steget |
| **Delrecept** | `DraftStep.stepRecipe`, `StepLinkSheet`, `StepLinkPicker`, `RecipeEditRepository.observeRecipesUsing`, `RecipeDao.observeStepLinks` | arket söker bland lagrade recept. Receptet självt, recept med tillfälligt id och recept som redan använder det här (också genom andra, så långt telefonen vet) visas inte: **Tandoor tar emot både sig självt och en cirkel med 200** |
| **Stegfil** | `core:model` `StepFile`, `DraftStep.file`, `Step.file` (`RecipeNutrition.stepFilesOf`, ur den lagrade JSON:en efter position; Room har bara bildlänken), `DrinkImageStore.copyFile`, `RecipeEditOutboxHandler.withUploadedFiles`, `RecipeService.uploadUserFile` | valfri filtyp, högst 20 MB (`StepFile.MAX_BYTES`), namnet kortas till 128 tecken med filändelsen kvar (längre är 400). Filen kopieras när du sparar och står i raden som `file.path`. Avsändaren laddar upp den efter konfliktkontrollen och precis före receptet, skriver in id:t i raden direkt (`OutboxDao.updatePayload`) och tar bort kopian, så ett nytt försök aldrig laddar upp samma fil två gånger. En fil som vägras (utrymmets filgräns, 400) lämnar raden FAILED i Väntande ändringar. Kopian ligger bland fotona och försvinner med kontot; en rad som slås ihop eller tas bort tar sin kopia med sig (`OfflineFirstRecipeEditRepository.write`). Exporten av väntande ändringar visar namnet, aldrig sökvägen. Demoläget behåller bara namnet |
| **Egna näringsvärden** | `core:model` `RecipeProperty`, `PropertyType`, `RecipeDraft.properties`, `Recipe.properties` (`RecipeNutrition.propertiesOf`), `NutritionSection`, `RecipeService.propertyTypes`, `RecipeEditRepository.observePropertyTypes/refreshPropertyTypes` (`sync_state` nyckel `property_types`, kolumnen `hash`) | typerna läses när formuläret öppnas och finns kvar offline. Avsnittet syns bara när det finns typer eller värden. Ett fält som lämnas tomt tas bort när receptet sparas, en lagrad nolla står kvar. Värdena är per portion, som webbens. `property_type` går som `{id, name}` med serverns namn just då, utan `unit`: ett annat namn döper om typen för hela utrymmet (`RecipeEditOutboxHandler.withServerPropertyTypeNames`, som nyckelord). Ett värde av en typ som tagits bort går inte med |

**Det som inte rörts skickas inte.** `RecipeEditPayloads.encode(draft, server)` tar med `step_recipe`,
`file` och `properties` bara när de skiljer sig från serverns kopia. Det som utelämnas står kvar på
servern (kontraktstestet), så ett sparande från ett formulär som inte rört dem kan inte ändra dem, och
en PATCH utan dem ser ut som förut. När den lagrade kopian är en obesvarad kropp finns inget att
jämföra med, och ett lagrat steg säger då allt (`file: null` tar bort filen). `withStoredNutrition` för
över `properties` och stegens `file` till den lagrade kopian, annars tappar en andra spara dem innan
svaret kommit. Raden bär också sådant som bara telefonen behöver (delreceptets namn i
`step_recipe_data`, typens `unit`); `forSending` tar bort det. En kvarhållen ändring från en äldre
version saknar fälten: `decode` tar dem från den lagrade receptkopian.

**Konflikter.** `stepsFingerprint` räknar flaggorna, delreceptet och filen först när de skiljer sig från
ett vanligt steg, så ett recept utan sådant har samma fingeravtryck som förut. Ett köat recept *med*
sådant ger en falsk konflikt en gång efter uppdateringen; ändringen är kvar och går att spara igen.
`sameContent` (svaret som kom bort) jämför bara det kroppen säger.

**Rättat på vägen:** `DraftStep.isEmpty` räknade ett steg med bara ett delrecept (eller en fil) som tomt,
så det togs bort på servern när receptet sparades.

**Tester:** `Phase4EditorContractTest`; `RecipeEditOptionsTest` (`:core:sync`, båda versionerna);
`RecipeEditorOptionsViewModelTest`; `RecipeEditorShot.EDITING_OPTIONS`, `LINK_PICKER`, `LINK_PICKER_EMPTY`
i referensbilds- och ATF-testerna; röktestet `Phase3SmokeTest.editorOptions_flagsSubRecipeAndNutrition_goWithThePatch`
(reglagen, arket och typerna under R8) och `Phase3SmokeTest.stepFile_chosenInTheSystemFilePicker_isUploadedBeforeThePatch`
(uppladdningen under R8, med systemets filväljare, se "Fas 4 komplettering 3").

**Referensbilder** (Screenshots 42262662432, bara dessa togs): nio ändrade där "Privat recept" eller
stegets reglage syns (`editor/phone_editor_new_*`, `phone_tall_editor_{editing,kept_edit,original}*`,
`tablet_portrait_editor_editing_light_sv`) och sju nya (`phone_tall_editor_options_*`,
`tablet_editor_options_light_sv`, `phone_editor_link_picker_*`).

**Kvar till senare:** en PDF på ett steg visas inte i appen (bilder visas i kokläget; `file_download`
kräver inloggning och går inte att visa med bildladdaren), den öppnas på webben. En ny egenskapstyp
skapas på webben. Cirkelkollen ser bara recept vars steg är lagrade.
<!-- /Fas 4 redigeraren som webben -->

<!-- per recept -->
## Inköpslistan per recept (`:feature:shopping`, `:core:model`, `:core:datastore`, `:core:sync`, `:core:database`, forslag/inkop-per-recept)

Förebild: Norish "View mode: By Store / By Recipe". **Bara vyn:** posterna på servern ändras inte och
Room är kvar på samma schema (en ny fråga, ingen ny kolumn).

- **Valet** (`ShoppingGroupBy.AISLE`/`RECIPE` i `:core:model`): "Visa per recept"/"Visa per avdelning"
  i listans meny (`ShoppingAction.ToggleGroupBy`, även för gäster). Sparas per konto som rutnätet:
  `ShoppingViewPreferences.groupBy` (`DefaultShoppingViewPreferences`), en egen strängmängd
  `recipe_accounts` i `shopping_view.preferences_pb` (`ShoppingViewStore.observeByRecipe`); konton som
  lämnat telefonen rensas ur båda mängderna. Butiksläget grupperar alltid per avdelning.
- **Dagen:** `ShoppingRecipeLabel.mealDate` kommer från den lagrade matsedeln
  (`ShoppingDao.observeMealDates`: `meal_plan.from_date` för måltider som listrecept eller poster pekar
  på), så den följer en flyttad måltid utan ny läsning och fungerar offline. En måltid utanför det
  lagrade fönstret har ingen dag.
- **Grupperingen** (`ShoppingGrouping.group(..., groupBy)`): ett avsnitt per listrecept
  (`ShoppingSection.recipe`, nyckeln `recipe-<id>`; samma recept två dagar blir två avsnitt), måltider
  efter dag, sedan recept utan måltid efter namn, sist "Övrigt" (`recipe-none`, `isOther`, över båda
  kolumnerna på surfplattan). Inom ett avsnitt butikens gångordning och sedan namnet. Sammanslagningen
  sker per avsnitt, och i "Köp senare"/"Avbockat" bara inom samma listrecept, så samma vara slås
  aldrig ihop mellan recept. "Bocka av alla" och delningstexten följer avsnitten.
- **Skärmen:** receptkortets rubrik är receptet, raden under "Tisdag 18 januari · 4 portioner · 2
  varor" (`recipeSectionDetail`, dagen som i matsedeln); en rad visar sin avdelning i stället för
  receptet, och TalkBack säger avdelningen en gång.
- **Tester:** `PerRecipeGroupingTest`, `PerRecipeViewModelTest`, `PerRecipeScreenTest`,
  `PerRecipeSyncTest` (`:core:sync`), `PreferencesShoppingViewStoreTest`, ATF och referensbilder
  (`ShoppingShot.LIST_BY_RECIPE`, `GRID_BY_RECIPE`: `*_shopping_by_recipe_*`,
  `phone_shopping_grid_by_recipe_light_sv`).
<!-- /per recept -->

<!-- Fas 5 läge -->
## Skriv ut eller spara som PDF (`:feature:recipes`, `:core:designsystem`, forslag/skriv-ut)

Receptets meny har "Skriv ut eller spara som PDF" när receptet finns sparat (också offline, i
demoläget och för gäster). Systemets utskriftsdialog skriver ut eller sparar som PDF.

| Del | Var | Beteende |
|---|---|---|
| **Sidan** | `RecipePrintDocument` (ren, testad) | HTML ur det skärmen visar just nu (`RecipeDetailUiState`): portionerna, formen och varje rads valda enhet, mängderna redan skalade och skrivna som i appen. Titel, beskrivning, portioner och tider, ingredienser med rubriker (två spalter från nio rader), numrerade steg med stegets egna ingredienser (också när skärmen fäller ihop dem), stegtexten som skärmen visar den, med mängden efter ordet som nämner ingrediensen (`StepItem.shownInstruction`, "Mängden i steget"), som Markdown (core:ui-läsaren, länkar bara http/https/mailto), anteckningar, källan. Visar receptet bara stegens ingredienser blir de översikten, som "Dela som text". All text escapas; serverns adress är inte med |
| **Orden** | `RecipePrintLabels`, `printLabels` i `RecipeDetailScreen` | skärmen skriver orden ur sina resurser (tider som i vyn, "Skalat för 20 cm form (× 0,69)" bara när en annan form är vald, stegets tid och delrecept) och skickar `RecipeDetailAction.Print`; ViewModel svarar med `RecipeDetailEffect.Print(state, labels)` |
| **Utskriften** | `RecipePrinter`, `RecipeDetailRoute` | en WebView utanför skärmen laddar sidan (inget skript, ingen fil- eller nätåtkomst, `textZoom` 100) och ger sin `createPrintDocumentAdapter` till `PrintManager` med A4 förvalt. Jobbets namn är receptets namn (PDF-filens förslag). WebView hålls tills sidan laddats och förstörs när jobbet är klart. Utan WebView-paket eller Activity: snackbaren "Det gick inte att öppna utskriften." |
| **Bilden** | `cachedImageDataUri` | bara om den redan finns i Coils cache (eller är demons inbyggda): `networkCachePolicy(DISABLED)`, nedskalad till 900 px och inbäddad som WebP i en `data:`-URI. Inget hämtas för utskriften |

**Varför WebView och inte `PdfDocument`:** WebView radbryter, delar upp sidorna och ritar bråktecknen
(`³⁄₁₁`) själv, och dialogens "Spara som PDF" kommer på köpet. Med `PdfDocument` hade appen fått
mäta och dela upp texten med `StaticLayout` för hand. Tabellvyn skrivs ut som en lista med steg.

**Tester:** `RecipePrintDocumentTest` (ordningen, stegens egna ingredienser, enhet/portioner/form,
översikt ur stegen, tid/mall/delrecept, Markdown och länkar, escaping, offline utan serveradress och
bara inbäddad bild, inga tomma delar, och genom den riktiga `RecipeDetailViewModel`: halva portioner
med svenska bråk (`¾ msk smör`, `1 ¼ dl`, `⅜ dl`), enhetsbyte till ml, mindre form, mängden i
stegets text för valda portioner (`Stek löken (1,5) i smöret (45 g).`), effekten) och
`RecipeScreensTest.theDetailMenuPrintsTheRecipeAsShown`. Menyn syns inte i referensbilderna, så inga
bilder ändrades. Ikonen `TandemIcons.Print` (Material Symbols Rounded "print", NOTICE).

## Fas 5 – läge (0.7.0 "I köket" och framåt)

Fas 5 "Plattform" är löpande (plan §10 Fas 5): varje punkt får ett eget "Klart när" när den
påbörjas, utöver planens minimikrav. 0.7.0 byggs i parallella banor (`fas5/<bana>`); versionen
sätts av integrationen. En rad per bana.

| Bana | Punkt | Klart när | Läge |
|---|---|---|---|
| handla | Sammanslagning i listvyn och rutnätsvy (plan §8.2) | Samma livsmedel i omräkningsbara enheter är **en rad** på listan, i butiksläget och i delningstexten ("3 dl + 200 g grädde" → "5 dl"), räknat med Tandoors egna omräkningar och bastabell, också offline (cachen per konto, läst med de små tabellerna); det som inte går att räkna om står kvar på samma rad ("5 dl + 1 st"); att bocka av en rad bockar av alla dess poster i **en** bulk och att avmarkera tar tillbaka alla, servern behåller raderna (kontraktstest mot 2.6.13 och 2.7.1). Rutnätet slås på i listans meny och minns per konto; rutorna följer butikens ordning och de sammanslagna raderna, tryck bockar av, lång tryckning öppnar Ändra; varje ruta är **en** TalkBack-nod med namn, mängd, avdelning, läge och åtgärder; ATF och referensbilder på telefon (stående, liggande), surfplatta i båda orienteringarna, mörkt, teckenstorlek 2 och svenska. | ✅ klart 2026-11-08 (PR 42477073185 och röktest "OK (37 tests)" 42477073270 på b237359; Contract 2.6.13/2.7.1 42474081585 och Tandoor-bevakning 42474081500 på e61ac91, kontraktstestet oförändrat sedan; referensbilder från Screenshots 42471117103), se "Sammanslagning och rutnät" |
| kok | Handsfree (#32), köksskärm (#41), pannstorlek (plan §8.1, §8.7) | **Handsfree:** volymknapparna byter steg när handsfree är på (aldrig medan ett larm ringer, aldrig när det är av); "nästa/tillbaka/upprepa" fungerar på en telefon med svensk igenkänning i telefonen; uppläsning läser steget. **Köksskärm:** öppnas från Idag och Mer, mörk, stor text, skärmen på, dagens recept med ett tryck till kokläget, timrarna stora; i CI ett test som kör skärmen tre timmar utan läcka eller omritningsloop, och röktestet öppnar den. **Pannstorlek:** recept med `diameter` skalas efter ytan ovanpå portionerna i receptet och kokläget, offline, och det står "Skalat för 20 cm form". **BEHÖVER ENHET** (ägaren): 9 av 10 med fläkten på, tre timmar på en riktig surfplatta | ✅ klart 2026-11-13 i CI (PR 43430976135, röktest "OK (40 tests)" 43430976120, Contract 2.6.13/2.7.1 43430976206 och Tandoor-bevakning 43430976211 på cc1d317c; referensbilder från Screenshots 42477018620); enhetsproven återstår, se "Kokläget i Fas 5" |
| planera | Påminnelse kvällen innan, "Tina ut" (plan §8.3), morgonnotisens tid och sommartidsfelet, det instabila core:sync-testet | En måltid vars anteckning har en rad "Påminn:" (eller "Remind:", valfri skiftläge) ger **en** notis kvällen innan i kanalen "Måltidspåminnelser" med radens text, en gång per måltid och kväll, också offline, aldrig för gäster eller i demoläget; flyttas måltiden, tas den bort eller förlorar raden (också genom synken) tas notisen bort; tryck öppnar Veckan på dagen. Fältet "Påminn kvällen innan" på Planera måltid skriver raden. Påslagen i Synk och lagring med vald tid (19.00), POST_NOTIFICATIONS frågas där. Morgonnotisen får vald tid (08.00). Båda planeras efter väggklockan i telefonens tidszon med en gemensam schemaläggare (engångsarbete per dag, ingen period), så sommartid och resor aldrig flyttar dem; tester med Europe/Stockholms omställningar i mars och oktober och byte av tidszon. core:sync-testerna stänger sin bakgrund deterministiskt (egen dispatcher, inga tysta tidsgränser). Skott och ATF på telefon (stående, liggande), surfplatta i båda orienteringarna, mörkt, teckenstorlek 2 och svenska. | ✅ klart 2026-11-13 (PR 43453333263 på 04f6d16, grön i försök 1, 2 och 3, röktest "OK (41 tests)" 43453333734, Contract 43453332797; referensbilder från Screenshots 43441536423), se "Påminnelser kvällen innan och på morgonen" |
| integration | 0.7.0 "I köket": banorna samlade på main och prövade tillsammans | Alla tre banorna på main; handsfree går också att slå på i Inställningar → Kokläge och timers (samma `AppSettings.handsfree` som kokläget ark, mikrofonen frågas när rösten slås på) och påminnelserna i Synk och lagring; röktestet kör banorna tillsammans: handsfree från inställningarna styr kokläget som öppnas från köksskärmen, köksskärmen visar timrarna från två recept i samma kokläge, och butiksläget som öppnas från rutnätet har de sammanslagna raderna och bockar av i **en** bulk. versionCode 9, versionName 0.7.0, CHANGELOG `[0.7.0] – 2026-11-13`, torrkörning grön | ✅ klart 2026-11-13 (PR 43479860265, röktest "OK (43 tests)" 43479862340 på bc248be, 25 min 42 s i emulatorn, jobbet 38 min av 50; torrkörning 43479860582 på bc248be; Contract 43464449468 på 29c154a, inget i dess sökvägar ändrades; referensbilder från Screenshots 43472197684), se "Integration av Fas 5 (0.7.0)" |
| komplettering-1 | Formens storlek till inköpslistan (plan §8.1); två recept sida vid sida i kokläget på expanded bredd (beslut) | "Lägg på inköpslistan" från receptet och kokläget i en annan form lägger på `servings × faktor` som Tandoors webb (arket visar "Skalat för 20 cm form (× 0,69)" och formens mängder, stegaren ändrar portionerna och formen står kvar; Idag och Kan laga nu oförändrade); enhetstest av faktorn och arket, Compose-test, skärmbilder och ATF för arket, röktestet lägger demons kladdkaka i 20 cm form på listan och ser 69 g smör. Två recept sida vid sida byggs **inte** förrän ägaren efter enhetsprovet bestämmer det (beslutet i "Kokläget i Fas 5" står kvar). | ✅ formen klar 2026-11-13 (PR 43499205628 och röktest "OK (44 tests)" 43499306407 på 74df357; referensbilder från Screenshots 43495860331, bara `shopping/*recipe_shopping_tin*`), se "Inköpslistan i vald form"; två recept sida vid sida väntar på ägarens beslut |
| kalender | Matsedeln i kalendern (#36, plan §3.1, §7), 0.8.0 | **Visa i telefonens kalender** (av som standard; Veckans meny och Mer → Inställningar): när den slås på frågas READ_CALENDAR/WRITE_CALENDAR i sammanhanget, och de kommande veckornas måltider (synkens fönster −14..+42 dagar) står i en egen lokal kalender "Tandem – matsedel" på telefonen, en händelse per måltid med måltidstyp och titel, vid måltidstypens tid (en timme) eller som heldag, skrivna från Room (offline). Kalendern följer matsedeln inom sekunder medan appen lever och skrivs om av WorkManager två gånger om dygnet, alltså **inom 24 h**; inga dubbletter, flyttade måltider flyttas, borttagna försvinner; avstängd, utloggad eller demoläge tar bort kalendern. Gäster får använda den. **Prenumerationslänk** (av som standard, inte för gäster eller i demoläget): en egen token med scope `mealplan` (aldrig kontots), adressen `…/api/meal-plan/ical/?access_token=…` att kopiera, dela eller öppna som `webcal://`, "Ny länk" återkallar den gamla, "Stäng av" återkallar, tokenen förlängs i förväg med samma adress; texten säger att alla med länken kan läsa matsedeln. Kontraktstest mot 2.6.13 och 2.7.1; i CI bevisade händelseavbildning (tidszon, sommartid, måltidstyper, flyttade och borttagna), idempotens och skrivningarna mot en exakt kalenderleverantör i Robolectric; Compose-, ATF- och referensbilder. **BEHÖVER ENHET** (ägaren): b) syns i Samsung Kalender/Google Kalender och uppdateras inom ett dygn; a) prenumereras i en kalender som stöder det. | ✅ klart i CI 2026-11-14 (PR 43533009740 på ebde838, röktest "OK (45 tests)" 43533169038 på ebde838, jobbet 41 min av 50; Contract 2.6.13/2.7.1 43530215254 på 643aec3 och Tandoor-bevakning 43523256160; referensbilder från Screenshots 43530230230); enhetsproven återstår, se "Matsedeln i kalendern" |
| klocka | Wear OS-appen (#33, plan §3.1, §7, B15): inköpslistan, timrarna och rutan på klockan, klockans egen token | Klockan bockar av en vara med telefonen avstängd och servern får det när klockan har nät, med **klockans egen token** (`read write`, 90 dagar, skapad av telefonen i Mer → Klockan och skickad som en Data Layer-förfrågan bara till en klocka i närheten; telefonens token lämnar aldrig telefonen). Avbockningar utan nät väntar i klockans utkorg och skickas som **en** `bulk` per läge; vakten stoppar vid första 403/401 ("Logga in igen på telefonen") och backar vid 429 och fel (5 min → 2 h). Koppla från tar bort token på servern och tömmer klockan; en utloggad kontos klocka tar bort sin egen token. Telefonens timrar syns på klockan som pågående aktivitet och larm, och Stoppa på ena sidan stoppar båda. Rutan visar antal, de första varorna och nästa timer. Demoläget och gäster kan inte koppla (sagt rakt ut). Release bygger och signerar `tandem-wear-<version>.apk` med samma nyckel; docs/WEAR.md. I CI: klockans utkorg, tokenutbytet genom en låtsad Data Layer, kontraktstestet mot 2.6.13 och 2.7.1, timerspeglingen med fakes, skärmbilder och ATF på liten rund, stor rund och fyrkantig klocka och Mer → Klockan på telefon och surfplatta. **BEHÖVER ENHET** (ägaren): en riktig klocka med telefonen avstängd | ✅ klart i CI 2026-11-14 (PR 43534354040 och röktest "OK (44 tests)" 43536699048 på 6dc3f96; Contract 2.6.13/2.7.1 43529423632 och Tandoor-bevakning 43529423772 på 843b73a, kontraktstestet oförändrat sedan; torrkörning med `tandem-wear-0.7.0-DRYRUN-throwaway-key.apk` 43529423920; referensbilder från Screenshots 43531944788, bara `wear/*` och `shell/watch_*`; på main 716264d: PR 43546121980, röktest 43546121878, Contract 43546121895); enhetsprovet återstår, se "Klockan" |
| butik | Påminnelse nära butiken (#34, plan §7, §8.2, §8.7), 0.8.0 | **Påminn mig nära butiken** (av som standard; Mer → Inställningar och butiksvalet på Handla): per Tandoor-butik en plats på telefonen ("Jag är i butiken nu – använd min position" en gång, eller en inklistrad geo:-länk, kartlänk eller koordinater), avstånd 100–500 m (200 m), platserna per konto i DataStore, aldrig till servern, i loggar eller diagnostik, borta med kontot. Påslagen: en geofence per påslagen butik i Google Play-tjänster (ENTER/EXIT, två minuters svarstid, ingen förgrundstjänst, ingen ständig plats, ingen avfrågning), inlagda igen efter omstart, appuppdatering och påslagen plats, alla borta när valet slås av, i demoläget och vid utloggning. Behörigheterna frågas i sammanhanget och i ordning: exakt plats, förklaring och sedan "Tillåt alltid", notiser. ENTER ger **en** notis per besök i kanalen "Inköpslistan" (`shopping`) bara när listan har saker kvar: "Du är nära Testbutiken – 7 saker på listan" (plural), tryck öppnar butiksläget för butiken; nästa först efter EXIT och tidigast tre timmar efter förra (ett besök utan EXIT räknas som slut efter tolv timmar). Aldrig i demoläget, gäster får den. Utan Play-tjänster döljs valet med en förklaring. **I CI:** besöksregeln, omregistreringen och notisens innehåll (enhets-, Robolectric- och röktest). **BEHÖVER ENHET** (ägaren): påminnelsen kommer inom 200 m och en gång per besök, batteri under 1 %/dag | ✅ klart i CI 2026-11-14 (PR 43579244824 på 912d393, röktest "OK (46 tests)" 43579392322 på 912d393, jobbet 44 min av 50; Contract 43577387790 på 934a30b; referensbilder från Screenshots 43577392843, bara `shopping/*store_reminder*` och `shopping/*store_choice_reminder*`); enhetsproven återstår, se "Påminnelse nära butiken" |
| integration-08 | 0.8.0 "På språng": banorna klocka, kalender och butik samlade på main och prövade tillsammans | Alla tre banorna på main; när ett konto loggas ut eller tas bort (också ett sparat konto som inte är aktivt) tas klockans token och kalenderlänkens `mealplan`-token bort i Tandoor med kontots token innan den försvinner, oavsett valet för kontots egen token, och den lokala kalendern slås av när kontot den visar lämnar telefonen; offline och med en trasig eller hängande krok går utloggningen igenom inom 10 s (enhetstester); Mer och Inställningar visar Klockan, Matsedeln i kalendern och Påminnelse nära butiken, gäster och demoläget följer samma regel i alla tre. Röktestet **körs** och ryms med god marginal (två emulatorer, var och en under 40 min). versionCode 10, versionName 0.8.0 (klockan samma ur `app/build.gradle.kts`), CHANGELOG `[0.8.0] – 2026-11-14`, RELEASE.md med klockans APK, torrkörning med båda APK:erna grön | ✅ klart 2026-11-14 (PR 43588166851 och röktest 43588166670 på 70db280: shard 1 "OK (14 tests)" 851 s, shard 2 "OK (32 tests)" 890 s, bygget 10 min, emulatorjobben 18 min av 40, hela körningen 29 min; torrkörning 43587957188 på 1045e57 med `tandem-0.8.0-DRYRUN-throwaway-key.apk` och `tandem-wear-0.8.0-DRYRUN-throwaway-key.apk`; inga referensbilder ändrade), se "Integration av Fas 5 (0.8.0)" |
| fix-08 | Granskningen av 0.8.0 och resterna från 0.7.0 | **Butik:** plats av och på medan appen lever lägger in geofencerna igen utan processtart (mottagare i körning medan något bevakas, förgrundskoll; manifestet lovar inte längre platssändningarna). **Klocka:** klockans token-begäranden går genom synkens skydd (nekad token, 403, 429 och i bakgrunden kretsbrytaren stoppar dem; svaret registreras), förnyelsen är en bakgrundsbegäran och försöker inte oftare än var 6:e timme efter ett misslyckande; klockans avbockningar väntar aldrig timmar på WorkManagers backoff (högst 4 min backoff, sedan 15 min; ett tryck försöker direkt). **0.7.0:** en handskriven "Påminn:"-rad i anteckningen skrivs inte över och måltidens rad behåller sin plats; ett recept med form över 200 (240 mm) stegar 239 och tillbaka; CHANGELOG `[0.7.0]` stämmer med bygget 001b17bc. Ett test per beteende, röktestet körs | ✅ klart 2026-11-14 (PR 43596722670 och röktest 43596722686 på 0be2708/c4a45dd: shard 1 "OK (14 tests)", shard 2 "OK (32 tests)"; inga referensbilder ändrade, Contract berörs inte); enhetsproven återstår, se "Granskningen av 0.8.0 (fix-08)" |
| kokvy | Enhetstestet 2026-11-14 (Galaxy S21 FE, 360 × 780 dp): B4 snabba stegbyten, B6 ringande timer under varningen, B10 "Före gåe…" | **B4:** två tryck på Nästa eller två volym ned inom 100 ms hamnar på steg 3 av 3 (ViewModelns sida är enda sanningen, bara en svepning rapporterar tillbaka); Compose-test med två tryck och två volymknappstryck utan att vänta, enhetstest med en eftersläpande skärm, röktestens två handsfree-scenarier oförändrade. **B6:** en ringande timer med Stopp står överst i timerytan, ovanför varningarna, som är en rad (tryck visar hela) medan något ringer; en klar timer står efter de som går; med två receptflikar och handsfree-raden behåller steget minst 96 dp och timerknappen i steget går att nå; 360 × 780 dp i textstorlek 1,0 och 2,0, liggande och surfplatta. **B10:** ingen sidknapp bryter ett ord: knappen tappar pilen och sedan texten (pilen med texten för TalkBack) i båda språken och textstorlek 2; skärmbild på 360 dp på svenska | ✅ klart i CI 2026-11-14 (PR 43612273208 och röktest 43612317858 på 1c5c033: shard 1 "OK (14 tests)", shard 2 "OK (32 tests)"; referensbilder från Screenshots 43610217814, bara `cook/*devicetest_*` nya och nio avsiktligt ändrade, se avsnittet); på en riktig telefon återstår ägarens prov, se "Enhetstestet 2026-11-14: kokläget" |
| rost | Röst och uppläsning efter enhetstestet 2026-11-14 (B1, B2, B3, B11; plan §8.1, #32) | **B1:** igenkännaren får aldrig ett språk utan region: appens "en" blir telefonens region när språket talas där ("en-GB"), annars språkets vanliga ("en-US", "de-DE"; svenska alltid "sv-SE"), och igenkännarens egna språklistor avgör när de finns (enhetstest av avbildningen). **B2:** fel 12 (stöds inte) och 13 (inte nedladdat) skiljs åt och tomma stödlistor är "okänt"; "inte nedladdat" ger "Röststyrning på <språk> behöver hämtas" med **Hämta** (`triggerModelDownload` med lyssnare), "Hämtar …", "hämtas senare" med "Försök igen" eller "gick inte" med Hämta igen, och lyssnar själv när språket finns; efter ett säkert fel slutar rösten (ingen omförsöksloop, inget upprepat felpip). **B3 (ägarens beslut "Båda vägarna"):** standard är bara igenkänning i telefonen; saknas appens språk där sägs det rakt ut med erbjudandet "Använd engelska kommandon: next, back, repeat?" och engelska kommandon i telefonen (samma hämtningsflöde), orden visas på engelska; den frivilliga inställningen **Använd telefonens taltjänst** (av som standard, i kokläget ark och Mer → Kokläge och timers) lyssnar på appens språk med telefonens vanliga taltjänst och `EXTRA_PREFER_OFFLINE`, texten säger att talet då kan gå över internet; utan taltjänst sägs det. Samma tolkning av kommandon på båda vägarna, inget ljud eller hörd text loggas eller sparas. **B11:** med uppläsning vald (eller begärd) och volymen för uppläsningen på 0 visar kokläget "Medievolymen är avstängd" med **Höj volymen** (`adjustStreamVolume`, `FLAG_SHOW_UI`), och hjälptexten nämner det. Enhets-, ViewModel- (falsk igenkännare/uppläsare) och Robolectric-tester, referensbilder och ATF för de nya lägena. **BEHÖVER ENHET** (ägaren): engelska och nedladdningen på en Samsung, svenska med taltjänsten, volymknappen | ✅ klart i CI 2026-11-14 (PR 43614034031 och röktest shard 1 "OK (14 tests)", shard 2 "OK (32 tests)" 43609084151 före ombaseringen på kokvy; referensbilder från Screenshots 43606352402 och, efter ombaseringen, 43616064455: bara `cook/*rost_*`, `cook/phone_fas5_handsfree_{sheet_*,unavailable_light_sv,microphone_dark}`, `shell/handsfree_settings_*` och `shell/settings_*cooking*`); enhetsproven återstår, se "Röst och uppläsning efter enhetstestet" |
| data | Enhetstestet 2026-11-14: B7 "Handla för veckan" dubblerar kvällens måltid från Idag, B8 tomt "Kan laga nu" vid första demostarten (plan §8.2, §8.3, §8.8) | **B7:** "Lägg på inköpslistan" på Idags "Ikväll" skickar måltidens id, så listreceptet får `mealplan` (Tandoor 2.6.13 och 2.7.1 sparar det, `ShoppingWritesContractTest.aListRecipeCreatedForAMealBelongsToTheMeal`), offline genom utkorgen och i demoläget; "Handla för veckan" visar då måltiden som "redan på listan" och lägger aldrig till den igen; ett listrecept av **samma recept utan måltid** med varor kvar att köpa (från receptet, kokläget, Idag före 0.8.0) täcker en måltid av receptet, den tidigaste (core:domain `MealsOnShoppingList`, enhetstest); arket på Idag räknar den måltidens rader. Sync-test mot falska 2.6.13 och 2.7.1 genom utkorgen, ViewModel- och Compose-test. **B8:** demoläget räknar "Kan laga nu" ur demodatabasen (alla lagrade recept, livsmedlen, skafferiet) varje gång den ändras, så en demostart på tom databas visar grupperna och "Går ut snart" utan omstart (sync-test som börjar bevaka före exempeldatan); ett riktigt kontos första synk läser grupperna före skafferiet: den första skafferiläsningen med varor efter en läsning utan skafferi frågar om "Använd upp" direkt i stället för efter minuten (sync-test, klockan står still). Room-schemat oförändrat (6). | ✅ klart i CI 2026-11-14 (PR 43626779258 och röktest 43626779201 på baac048: shard 1 "OK (14 tests)", shard 2 "OK (32 tests)"; inga referensbilder ändrade, Contract berörs inte: kopplingen fanns redan i `ShoppingWritesContractTest`); demons första start och "Handla för veckan" på en riktig telefon återstår för ägaren, se "Enhetstestet 2026-11-14: inköpslistan och Kan laga nu" |
| larm | Enhetstestet 2026-11-14 (Galaxy S21 FE): B5 larmkanalen under "hög", B9 larmet bara fyra sekunder med olåst telefon, B14 ljust navigeringsfält under larmskärmen, T2 Live Update på Samsung | **B5:** en larmkanal under nivån "hög" (Tyst → Larm på Samsung ger "standard" med ljud) räknas som fel: kokläget, Mer → Kokläge och timers och Behörigheter varnar ("Visa som popup-fönster"), knappen öppnar kanalens egna inställningar, och matrisen nivå 2/3/4 × ljud/inget ljud × helskärmsbehörighet är enhetstestad (en varning per fel, aldrig dubbelt ljud). **B9:** ett ringande larm ligger aldrig i en grupp med timernotiserna eller ringtjänstens notis (som är tyst på `timer_ongoing`), är kategori alarm, pågående, högsta prioritet och larmar själv, med "+1 min" och "Stopp"; Robolectric-test på den byggda notisen; hjälptexten i Behörigheter förklarar Popup-stil. **B14:** larmskärmen och dess systemfält är mörka i appens ljusa och mörka tema; tema- och fönstertest plus referensbilder. **T2:** BYGGE säger att Samsung inte visar någon Live Update och att processdöden är verifierad. Referensbilder och ATF för de nya varningarna (telefon, liggande, surfplatta i båda orienteringarna, mörkt, teckenstorlek 2, svenska); röktestet körs | ✅ klart i CI 2026-11-14 (PR 43632641496, röktest 43632640740 på 7ea5590: shard 1 "OK (14 tests)", shard 2 "OK (32 tests)" efter en omkörning av shard 2, vars första försök föll på receptredigerarens underrecept i Phase3SmokeTest, utanför banan; Contract 43632641439; referensbilder från Screenshots 43622914462 och 43629944084, bara `timer/*devicetest_alarm_screen_*`, `cook/*devicetest_alarm_no_pop_up_*`, `cook/phone_alarm_channel_off_light_sv`, `shell/settings_*permissions*` och `shell/settings_*devicetest_*no_pop_up*`); på en riktig telefon återstår ägarens prov, se "Enhetstestet 2026-11-14: larmen" |
| mer | Enhetstestet 2026-11-14: B12 Behörigheter utan mikrofon, kalender och plats, B13 "Stäng kalkylarket", T1 röktestet på en svensk Samsung (plan §8.7, §6.6, §6.7) | **B12:** Mer → Behörigheter har raderna Mikrofon (handsfree), Kalender (matsedeln i telefonens kalender) och Plats (påminnelsen nära butiken, med nivån exakt + "Tillåt alltid" som påminnelsen behöver: "Tillåtet alltid", "Bara när appen används", "Bara ungefärlig", "Inte tillåtet"), var och en med läge, varför och en knapp till appens sida i Androids inställningar, lästa igen när sidan kommer tillbaka; utan Play-tjänster säger platsraden varför i stället; "Ingen position" är ersatt. Inget frågas på sidan. Compose-, ViewModel- och enhetstester, referensbilder och ATF på telefon (stående, liggande), surfplatta i båda orienteringarna, mörkt, teckenstorlek 2 och svenska. **B13:** TalkBack säger "Stäng arket" om skrimmet bakom bottenark och "Meddelande" om snackbaren (appens values-sv ersätter Compose UI:s `close_sheet` och Material 3:s `m3c_snackbar_pane_title`), övriga svenska ark-, meny- och dialogsträngar granskade; ett test i `:app` läser den lösta svenska strängen och skrimmet i ett riktigt `ModalBottomSheet`. **T1:** röktestet går på en riktig telefon på svenska utan lokal patch: appens språk sätts till engelska efter `pm clear`, Samsungs batteritips efter första synken trycks bort, köksskärmens test rullar till kvällens middag, systemets väljare känns igen på svenska; emulatorn grön med lika många tester; BYGGE beskriver körningen på en egen telefon | ✅ klart i CI 2026-11-14 (PR 43639727846 och röktest 43639742988 på 84abd1a: shard 1 "OK (14 tests)", shard 2 "OK (32 tests)", lika många som förut; referensbilder från Screenshots 43637917638, bara `shell/devicetest_feature_permissions_*` nya och `shell/settings_*permissions*` avsiktligt ändrade; Contract berörs inte); på telefonen återstår ägarens prov av sidan, TalkBack-namnen och röktestet, se "Enhetstestet 2026-11-14: Behörigheter, skärmläsaren och röktestet" |
| stortext | Enhetstestet 2026-11-14 omgång 3 (Galaxy S21 FE, största text och skärmzoom, 320 × 693 dp): B22 text som trycks ihop eller kapas utanför kokläget, B18 offline-sökningens antal (plan §6.6) | **Text bryts aldrig mitt i ett ord** (regeln i docs/design/README.md "Textstorlek och radbrytning"): en etikett med något efter får sin bredd först och det andra flyttar till en egen rad (`LabelRow`), listrader med bild ställer texterna under bilden (`MediaRow`), namn på kort får fler rader och karusellkorten blir bredare vid teckenstorlek ≥ 1,5. **B22:** receptvyns "Ingredienser" med "Tryck för att bocka av", portionerna och formen med plus/minus, ingrediensraderna; receptlistan som lista och rutnät; Idags synkrad med "Synka nu", karusellernas rubriker och kort, Går ut snart och måltidsraderna. **B18:** "3 recept" står kvar på en rad med offline-ledtråden under, också på 360 dp i teckenstorlek 1,0. Genomgång av samma mönster i Handla för veckan, Planera måltid, inköpsarket, Synk och lagring, påminnelsetiden, Mer, bannrarna för synk och inloggning och receptredigeraren. I CI: `LabelRowTest` (bredvid i 1,0, under i 2,0), `assertNoWordBreaks` och ATF i `RecipesLargeTextTest` och `TodayLargeTextTest`, skärmbilder 320 × 693 dp i 2,0 (ljust, mörkt, svenska) och 360 × 780 dp i 1,0; skärmbilderna i 412 dp och 1,0 oförändrade. Flikraden och kokläget hör till banan liggande. **BEHÖVER ENHET** (ägaren): samma skärmar på telefonen med största text och skärmzoom | ✅ klart i CI 2026-11-15 (PR 43651845926 på aacfd74, röktest 43656216626 på ebc55b5: shard 1 "OK (14 tests)", shard 2 "OK (32 tests)"; referensbilder från Screenshots 43650120813, nya `recipes/*devicetest_*` och `home/*devicetest_*`, avsiktligt ändrade bilder i teckenstorlek 2 och pseudospråken; Contract berörs inte); på telefonen återstår ägarens prov, se "Enhetstestet 2026-11-14: största text utanför kokläget" |
| liggande | Enhetstestet 2026-11-14, omgång 3 (Galaxy S21 FE): B20 kokläget i liggande läge, B21 Mer utanför bild i liggande läge, B22 flikarnas namn brutna vid största text, K1 kokrubriken bryter ord, K2 timerraden bryter ord, K3 "Föregående" i liggande och "0 s kortare" (plan §6.5, §6.6) | **B20:** ett brett men kort fönster (minst 600 dp brett och under 480 dp högt, telefon i liggande läge) ger kokläget `SHORT_WIDE`: steget med en smal rubrik till vänster, sidokolumnen med ringande timrar (Stopp överst, ovanför varningarna), handsfree, övriga timrar och sidknapparna i en rad; vid 780 × 360 dp och teckenstorlek 1,0 syns minst fyra hela rader av steget, vid 693 × 320 dp och 2,0 minst två; surfplattor och andra höga breda fönster har kvar två delar; vridning behåller steg, timrar och öppen "Justera tiden". **B21:** alla fem flikar syns och går att trycka på vid 780 × 360 dp och vid 693 × 320 dp med 2,0 (skalets korta skena). **B22-flikar:** ingen fliketikett bryts inne i ett ord vid 320 × 693 dp och 2,0; får de inte plats visas bara ikonerna och TalkBack säger namnen. **K1:** kokrubrikens namn bryts bara mellan ord (högst två rader, sedan …); utan plats ligger textstorlek och "Laga ett recept till" i en ⋮-meny. **K2:** `TimerBarItem` bryter aldrig ett ord i timerns namn (texterna över knapparna när de annars skulle bli för smala, en ringande timers Stopp först), för alla som använder den. **K3:** sidknapparna bryter inget ord i liggande läge; "Justera tiden" läser aldrig upp ett steg på 0 s. Compose-, enhets- och Robolectric-tester, referensbilder och ATF; röktestet körs | ✅ klart i CI 2026-11-15 (PR 43660290931 och röktest 43660290874 på 77afbf3: shard 1 "OK (14 tests)", shard 2 "OK (32 tests)", lika många som förut; referensbilder från Screenshots 43651107198, nya `cook/*liggande*`, `shell/devicetest_tabs_*` och `ui/timer_bar_item_narrow_*`, avsiktligt ändrade kokrubriken och sidknapparna i `cook/small_devicetest_*`, `cook/phone_*font2*` och `cook/phone_landscape_*`, skalets `shell/*phone_landscape_*` (kort skena) och `shell/timer_hud_phone_*font_scale_2*`; Contract berörs inte); på telefonen återstår ägarens prov, se "Enhetstestet 2026-11-14, omgång 3: liggande läge, flikarna och kokrubriken" |
| offline | Enhetstestet 2026-11-14, omgång 3 (Galaxy S21 FE mot en riktig Tandoor 2.6.13): B19 "Offline" kvar i minuter efter att nätet kommit tillbaka; N1 var "Ny dryck" finns (plan §3.5, §5.4) | **B19:** alla offlinemarkeringar följer **en** status (`ServerReachability`): skalets chip, raden "Offline: visar det som sparats i enheten" på Idag, receptvyn och sökningens "Offline: söker bland recepten på enheten". Offline = inget nät, eller så var serverns senaste svar ett anslutningsfel; varje svar från servern (en synk, kön, en receptläsning) tar bort markeringarna och ett anslutningsfel sätter dem, utan omstart, återupptagning eller dra-för-att-uppdatera. När nätet kommer tillbaka efter ett fel skickas **en** serverkontroll efter 3 s stabilt nät, högst en per 30 s, aldrig medan skyddet (§5.4) håller tillbaka bakgrundsanrop, och ingen alls om inget har misslyckats; samma nätövervakare som synken. Ett recept som öppnats offline läses om när appen är online igen, och en sökning som inte nådde servern frågar igen. Enhetstester med falskt nät och klocka (offline → online efter fördröjningen, lyckat anrop tar bort, misslyckat sätter, inga anropsskurar när nätet fladdrar, skyddet håller tillbaka, demoläget aldrig offline) och ViewModel-tester för skalet, Idag, receptvyn och listan; röktestet körs. **N1:** inget fel, vägen står i avsnittet. Inga skärmar ändras (bara när markeringarna visas). **BEHÖVER ENHET** (ägaren): starta utan nät, slå på nätet med appen i förgrunden; chip och rad försvinner inom några sekunder | ✅ klart i CI 2026-11-15 (PR 43663865736 på 86da9f4; röktest 43665560477 på 1db4a5c: shard 1 "OK (14 tests)", shard 2 "OK (32 tests)", lika många som förut; inga referensbilder ändrade; Contract berörs inte); på telefonen återstår ägarens prov, se "Enhetstestet 2026-11-14, omgång 3: offlinemarkeringarna" |
| resten | Enhetstestet 2026-11-14, omgång 3, sent inkomna: B15 ny måltidstyp inte vald och felet utom synhåll, B16 starttiden mäts aldrig, B17 demotimer efter inloggning, F1 Idags tomma rader och raden Nya, ägarens skärmbilder S1–S3 (plan §6.2, §6.6, §8.1, §8.3) | **B15:** en måltidstyp som skapas under Planera måltid är vald direkt och förblir vald när utkorgen skickat den (temp-id → server-id, `MealPlanRepository.observeMealTypeId`), också på en server utan måltidstyper och offline (måltiden väntar på typens CREATE); ett stoppat sparande rullar till första fältet som saknas, fokuserar det om det är ett textfält och säger vad som saknas ovanför knappen (`liveRegion`), vid varje försök. **B16:** en kallstart mäts och syns i Diagnostik (`ColdStartGate`: första aktiviteten högst 2 s efter `Application.onCreate`; Android 15+ dessutom `ApplicationStartInfo` = kall start för en aktivitet, läst utanför huvudtråden); en varm start och en process startad för bakgrundsarbete räknas inte. **B17:** inga demotimrar (gående, ringande, klara) med larm och notiser finns kvar när demoläget lämnats för ett konto eller introt, också om appen stängdes i demoläget (`DemoTimerCleanup`, `TimerController.cancelSource`); kontots timrar rörs inte. **F1:** Idags text om tomma rader säger "efter första synkningen" bara före den första synken, efteråt vad som fyller raderna; Nya = serverns senast tillagda recept, nyast först, högst 20, också när inget lagts till senaste veckan. **S1/S2:** karusellrubrikerna på Idag och receptnamnet under Planera måltid har företräde: knappen står bredvid bara när rubriken (och underrubriken) ryms på en rad var, annars under. **S3:** att dra i sökresultaten under Recept medan sökfältet har fokus döljer tangentbordet och släpper fokus; sökfältet rullas helt in när det får fokus. I CI: `PlanMealViewModelTest` (tre nya), `PlanMealRoundThreeTest`, `ColdStartTest`, `DemoTimerCleanupTest`, `SyncEngineTest.nyaListsTheNewestRecipesAlsoWhenNoneWasAddedThisWeek`, `TodayRoundThreeTest`, `RecipeSearchKeyboardTest`, ATF och skärmbilder 360 × 780 dp i 1,0 och 320 × 693 dp i 2,0. **BEHÖVER ENHET** (ägaren): samma steg på Galaxy S21 FE mot den riktiga servern | ✅ klart i CI 2026-11-15 (PR 43678242499 och röktest 43678269689 på 62802a5: shard 1 "OK (14 tests)", shard 2 "OK (32 tests)"; referensbilder från Screenshots 43676697642; avsiktligt ändrade `home/phone_today_full_light`, `home/*today_nothing_planned*`, `home/phone_today_want_to_cook_light_sv`, `mealplan/phone_plan_meal_chosen_light`, `phone_plan_meal_edit_font2_light`, `phone_plan_meal_light_en_xa`, `phone_plan_meal_title_dark_sv`; Contract berörs inte); på telefonen återstår ägarens prov, se "Enhetstestet 2026-11-14, omgång 3: de sent inkomna fynden" |
| komplettering-enhet | Luckorna efter enhetstestet som går att täppa till utan telefon: det instabila kalenderröktestet, ett kontraktsfaktum för raden Nya, "Lägg till i matsedeln" vid största text, referensbilderna som varje inspelning skrev om, det föråldrade reglaget i påminnelsen nära butiken | **Kalendern:** att stänga av "Visa i telefonens kalender" (och utloggning, demoläge, konto som lämnar) sparar "av" och tar bort kalendern i samma steg under skrivlåset, så ingen väntande skrivning lägger tillbaka den; ett Robolectric-test som håller "av" medan en skrivning kommer in, och röktestet `Phase5KalenderSmokeTest` grönt i flera körningar i rad utan högre tidsgräns. **Nya:** `Phase5NyaContractTest` (eget steg, `fas5/nya/`, `fas5.nya`) visar mot 2.6.13 och 2.7.1 att `new=true&sort_order=-created_at&page_size=20` ger de nyaste först och det bakåtdaterade receptet efter alla nya. **Knappen:** vid teckenstorlek 2 på 320 dp kapas inte "Lägg till i matsedeln (…)" (kortare etikett utan dagen, TalkBack läser dagen), test med `assertNoWordBreaks` och omspelade referensbilder. **Skärmbilder:** en ny inspelning ändrar inga incheckade bilder utöver de avsiktliga. **Reglaget:** `SliderState`-varianten, ingen varning, oförändrade referensbilder. | ✅ klart i CI 2026-11-15 (PR 43688530582 och röktest 43689303843 på 5a2b63a, PR 43694171635 och röktest 43694171650 på 97c1994 med rättningen av `Phase1bSmokeTest`: shard 1 "OK (14 tests)", shard 2 "OK (32 tests)"; torrkörning med båda APK:erna 43691564280 på 8774163; Contract 2.6.13/2.7.1 43684997721 och 43686684066; referensbilder från Screenshots 43686612108, bara de två `mealplan/phone_largest_devicetest_plan_meal_*_font2_light_sv`, och 43676697642 för de nio inaktuella; röktestet körs två gånger till på main), se "Komplettering efter enhetstestet" |
| rss | Inkorg för recept (#35, plan §7, §8.4, §10 Fas 5), 0.9.0 | **Minimikravet:** ett oläst inlägg i en vald kategori i användarens Miniflux importeras med **två tryck** – inlägget (förhandsvisningen) och **Importera** – till samma granskning som en delad länk (#18): importen öppnas med inläggets adress och hämtar den direkt, och att godkänna granskningen markerar inlägget "Importerad" (och läst i Miniflux när valet är på); bevisat i `InboxViewModelTest` (inkorgens ViewModel genom importens ViewModel) och `RecipeImportViewModelTest`. **Allmän Miniflux-klient** (adress + API-nyckel i `X-Auth-Token`, egen OkHttp-klient, inget serverspecifikt), av som standard, inställd under Mer → Inställningar → Inkorg för recept; nyckeln krypterad, aldrig i loggar, säkerhetskopior eller sparat tillstånd. **Offline:** inläggen (titel, flöde, datum, bild, utdrag) ligger i Room (schema 7, `inbox_entry`, migrering 6 → 7 testad) och visas utan nät; uppdateras när inkorgen öppnas, med dra för att uppdatera och av WorkManager var 4:e timme med nät bara medan inkorgen är på. "Markera som läst" utan import, skickas direkt eller vid nästa uppdatering. **Utloggning/borttaget konto/Koppla från** tar bort nyckel, val och inlägg (`AccountRemovalHook`, `deleteAccountData`, test). **Eget skydd** (nekad nyckel stoppar, 429/403-paus, brytare för bakgrunden) som aldrig rör Tandoors `SyncGuard` och tvärtom (test åt båda hållen). Gäster läser men importerar inte; demoläget har en inbyggd inkorg utan nät. Vägar in: Recepts verktygsrad (antal nya) och "Nytt i inkorgen" på Idag (Anpassa Idag). **Kontraktstest** `MinifluxContractTest` mot en tillfällig Miniflux 2.3.4 (version och digest) med PostgreSQL och ett flöde i jobbet (`miniflux-contract.yml`): kategorier med olästa, olästa inlägg nyast först, markera läst, nekad nyckel; inspelningarna i `api-schema/fixtures/miniflux/2.3.4/`. Skärmbilder och ATF på telefon (stående, liggande), surfplatta i båda orienteringarna, mörkt, svenska och teckenstorlek 2. **BEHÖVER ENHET** (ägaren): mot den egna Miniflux-servern | ✅ klart i CI 2026-11-15 (PR 43719560265 på 225e156; Miniflux contract 43717226807 och Contract 2.6.13/2.7.1 43717226790 på e6db5d2, inget i deras sökvägar ändrades sedan; referensbilder från Screenshots 43717233137, bara `inbox/*` och `home/*today_inbox*`, `home/phone_today_customize_inbox_light_sv` nya, inga andra ändrade; röktestet körs på grenens sista SHA, inget eget röktestscenario, se "Inkorgen för recept") |
| funktioner | App Functions (plan §8.7: en assistent kan "lägga till mjölk på listan"), 0.9.0 | **"Lägg till mjölk på listan"** genom App Functionen `addToShoppingList(text = "mjölk")` lägger "mjölk" på inköpslistan genom **utkorgen**, tolkat exakt som Handlas "Lägg till" (core:data `ShoppingInput`), och servern får posten när utkorgen töms (`DefaultAssistantActionsTest.milkGoesOnTheListThroughTheOutboxAndReachesTheServer` mot de riktiga repositorierna och Tandoor 2.6.13/2.7.1, `TandemAppFunctionsTest` genom `AppFunctionManager`, röktestet `Phase5FunktionerSmokeTest` genom systemets `cmd app_function` i den minifierade appen). **Varje funktion** står i "App Functions" med sitt exakta namn, id och sina parametrar. Allt är **av** tills "Låt assistenten använda Tandem" (Mer → Assistenten) slås på; avstängt, låst app (utan "Tillåt assistenten när appen är låst"), utloggad, gäst (skrivning) och säkert läge (skrivning) ger tydliga fel; demoläget fungerar på demodata. Ingen funktion tar bort något. Android 16 (API 36) och senare. | ✅ klart i CI 2026-11-15 (PR 43769062855 och röktest 43769062861 på 1f9e40a: shard 1 "OK (14 tests)", shard 2 "OK (33 tests)" med `Phase5FunktionerSmokeTest`; referensbilder från Screenshots 43765106604, bara `shell/assistant_*` och `shell/lock_phone_on_assistant_light*`); på en riktig telefon återstår ägarens prov, se "App Functions" |
| sdk37 | Target SDK 37 (Android 17), 0.9.0 "Till hands" (plan §10 Fas 5, §5.5, §6.5) | **targetSdk 37 på main** för telefonappen, testappen (`:smoke`) och `:benchmark` (katalogens `targetSdk`); Wear OS-appen stannar på 36 med skälet skrivet. **Varje beteendeändring i Android 17** (för appar med target 37 och för alla appar, från developer.android.com) står i "Target SDK 37" med om den rör Tandem, var, och vad som gjordes. **Lokalt nätverk:** en server på hemnätverket (RFC 1918, länklokal, CGNAT utan VPN, IPv6 ULA/länklokal, direktanslutna rutter, `.local`) fungerar på Android 17: introt frågar `ACCESS_LOCAL_NETWORK` i sammanhanget innan något skickas (förklaring + Tillåt), ett nej ger felet "Tandem får inte använda ditt lokala nätverk" med vägen till Androids inställningar, en anslutning som ändå stoppas blir `TandemError.LocalNetworkDenied` (räknas som offline, aldrig kretsbrytaren) i stället för en timeout, och Mer → Behörigheter har raden Lokalt nätverk (bara på Android 17+); samma fråga och fel för Miniflux i inkorgens inställningar; beslutslogiken enhetstestad (adressreglerna, interceptorn, introts flöde, raden, Robolectric på SDK 36 och 37). **CI grönt**, röktestet kört på Googles API 37-emulator (`android-37.0`, `google_apis`, x86_64). | Klar: på main 39b0ad0f (2026-11-15); PR 43731863459, röktestet på API 37 43731863472 (`OK (14 tests)` + `OK (32 tests)`) |
| las | Lås appen (plan §5.5, §10 Fas 5 "biometrisk lås"), 0.9.0 | **Av/på och tiderna:** Mer → Säkerhet → Lås appen är av som standard; att slå på kräver att telefonens skärmlås bekräftas en gång (systemets `BiometricPrompt`, `BIOMETRIC_STRONG` eller `DEVICE_CREDENTIAL`), och utan skärmlås går det inte att slå på (sidan förklarar och öppnar systemets säkerhetsinställningar). "Lås efter" Direkt / 1 min (standard) / 5 min / 15 min räknas **bara i bakgrunden** (processens ON_STOP, skärmen av inräknad) på `elapsedRealtime`; en kallstart låser alltid; att slå på låset med appen öppen låser den inte (`AppLockPolicyTest`, `DefaultAppLockTest` med falsk klocka, också en sovande telefon vars timer är sen). **Låst:** innehållet ritas inte, läses inte av TalkBack och kan inte tryckas på, låsskärmen ("Lås upp", prompten öppnas av sig själv) ligger i ett eget fönster över appens öppna ark och dialoger, Recents visar ingen bild (`setRecentsScreenshotEnabled(false)`, ingen FLAG_SECURE). **Undantagen bevisade med tester:** larmskärmen är en egen aktivitet på låsskärmen och varken den, timrarnas tjänst och mottagare, widgetarnas mottagare, rutan, klockans lyssnare eller butikspåminnelsens mottagare håller låset (`AppLockSurfacesTest`); notis, djuplänk, delning och genväg väntar och når sitt mål efter upplåsningen (`AppLockGateTest` med falsk autentiserare); widgetarna och rutan visar "Låst – öppna Tandem"/"Låst" medan låset är på (`WidgetStatesTest`, `WidgetSessionTest`); App Functions får `AppLock.unlockedWithinTimeout()`. Referensbilder och ATF för låsskärmen och sidan (telefon i båda orienteringar, surfplatta i båda, mörkt, svenska, teckenstorlek 2). Röktestet oförändrat (låset av). | ✅ klart i CI 2026-11-15 (PR 43739215393, röktest 43739215318: shard 1 "OK (14 tests)", shard 2 "OK (32 tests)", Contract 43739215296 på 8e50683a; referensbilder från Screenshots 43734179632: bara nya bilder för låsskärmen, `app/*lock*` och `shell/lock_*`, inga befintliga ändrade); på telefonen återstår ägarens prov med fingeravtryck/pinkod och larmet medan appen är låst, se "Lås appen" |
| integration-09 | 0.9.0 "Till hands": banorna sdk37, rss, las och funktioner samlade på main och prövade tillsammans; Fas 5 klar utom två recept sida vid sida (ägarens beslut efter köksprovet) | Alla fyra banorna på main; App Functions frågar `AppLock.unlockedWithinTimeout()` före varje läsning och skrivning och vägrar (`LOCKED`) medan appen är låst om inte "Tillåt assistenten när appen är låst" är på (`DefaultAssistantActionsTest`); inkorgens Miniflux-nyckel, val och inlägg går med kontot (`RecipeInboxSchedule` i `AccountRemovalHook`-mängden, `RecipeInboxRepositoryTest`); Android 17:s fråga om lokalt nätverk gäller också en Miniflux hemma (`LocalNetworkInterceptor` i Miniflux-klienten, `InboxProblem.LOCAL_NETWORK`); larmet, widgetarna och rutan hålls utanför låset (`AppLockSurfacesTest`, `WidgetStatesTest`); Mer visar Inkorg för recept och Assistenten sist under Inställningar, Lås appen under Säkerhet och Lokalt nätverk i Behörigheter, och gäster och demoläget följer samma regel i alla fyra. Röktestet **körs** med ett billigt nytt scenario (`Phase5TillHandsSmokeTest`: demoinkorgen → Importera → importens granskning, Mers nya sidor, låssidan utan skärmlås) och ryms med god marginal. versionCode 11, versionName 0.9.0 (klockan samma ur `app/build.gradle.kts`), CHANGELOG `[0.9.0] – 2026-11-15`, ROADMAP och RELEASE.md, torrkörning med båda APK:erna grön | ✅ klart i CI 2026-11-16 på grenen (PR 43780244324 på eb9597ff; röktest 43780414236 på c55e2d95: shard 1 "OK (15 tests)" 849 s med `Phase5TillHandsSmokeTest` (cirka 20 s), shard 2 "OK (33 tests)" 792 s, bygget 11 min, emulatorjobben 17 min 28 s och 16 min 12 s av 40; torrkörning 43780244274 på eb9597ff med `tandem-0.9.0-DRYRUN-throwaway-key.apk` och `tandem-wear-0.9.0-DRYRUN-throwaway-key.apk`; Miniflux contract 43783462380; Contract 43783460106 grön mot 2.6.13, 2.6.15 och 2.7.1; inga referensbilder ändrade). **Tandoor 2.7.3** (säkerhetsrelease 2026-11-15, nu `latest`) är röd i Contract och Tandoor-bevakningen (43783464739), utanför 0.9.0: se "Integration av Fas 5 (0.9.0)" |
| fix-09 | Granskningen av 0.9.0: låset vid läsfel, inkorgens bilder och Miniflux-skyddet efter omstart (plan §5.4, §5.5) | **Låset:** ett läsfel i inställningsfilen (standardvärdena, låset av) följt av det sparade "på" lämnar appen **låst** och App Functions vägrar; bara att slå på låset i appen lämnar det öppet (`DefaultAppLockTest`, `AppLockPolicyTest`, `PreferencesSettingsStoreTest`). **Bilderna:** fem 404 från en främmande värd pausar inte bilderna från Tandoors origin, och varje origin har sin egen bildtakt (`ImageClientTest`). **Miniflux:** efter en 401 skickar en ny process (nytt `MinifluxGuard`) ingenting – varken bakgrundsuppdateringen, användarens uppdatering, kategorierna eller ett väntande "läst" – tills en ny nyckel anges; en `Retry-After` håller också efter omstarten (`RecipeInboxRepositoryTest`). Inga skärmar ändrade, inga referensbilder | ✅ klart i CI 2026-11-16 (PR 43791232609, Contract 43791232629 och röktest 43791232613 på fcd6eff1: shard 1 "OK (15 tests)", shard 2 "OK (33 tests)"; inga referensbilder ändrade) |
| komplettering-09 | Tandoor 2.7.3 (säkerhetsreleasen 2026-11-15): Contract `latest` och Tandoor-bevakningen röda (ägarens beslut: egen bana) | Orsaken till 500:an från `PUT /api/recipe/{id}/shopping/` är utredd i Tandoors källkod: ett **fel** i 2.7.3 (commit a4f91e5, ingrediens-id blir en `values_list`-QuerySet som läses som Ingredient-objekt), i en väg appen aldrig anropar; `Phase2ContractTest` gör då listreceptet på appens sätt och prövar resten. Ny semantik är baslinje för 2.7.3: gästens 400 för ett nytt livsmedel (formen prövas), `filter_id` och de andra `_id`-fälten, lagerplats utan hushåll 500 (`TandoorRelease`, `expectedFor` i Fas 2 och Fas S). Klienten: `NestedCreateRefusal` gör gästens 400 till en nekad skrivning (`forbidden`, rollen läses om, utkorgen stannar; `NestedCreateRefusalTest`, `ShoppingReviewSyncTest` med 2.7.3:s inspelade svar), "Vill laga"-boken skickar `filter_id` och läser det när objektet saknas (`BookWritesContractTest` mot alla versioner, `RecipeBookRepositoryTest`, `BookMappersTest`). `api-schema/fixtures/2.7.3/` med FACTS.md, `DtoFixturesTest` mot 2.7.3, bevakningens granskade skillnader för 2.7.3 i `reviewed-changes.json`. Contract grön mot 2.6.13, 2.6.15, 2.7.1, 2.7.2 och 2.7.3. `TandoorVersionTable.TESTED` **oförändrad** (ägarens godkännande) | ✅ klart i CI 2026-11-16 (PR 43807519382 och Contract 43807519376 på cf7753d8; röktest 43807622362 på cf7753d8: shard 1 "OK (15 tests)", shard 2 "OK (33 tests)"; Contract 43802306408 grön mot 2.6.13, 2.7.1 och 2.7.3 och 43801239264 mot 2.6.15 och 2.7.2; Tandoor-bevakning 43805135308: 2.7.3 och `latest` grönt, 0 ogranskade skillnader, kvar bara "not in TESTED: 2.7.3"; inga referensbilder ändrade). Ägarens beslut: 2.7.3 i `TESTED`, ärende uppströms om PUT-felet |
<!-- /Fas 5 läge -->

<!-- Fas 5 sdk37 -->
## Target SDK 37 (Android 17; `:app`, `:core:network`, `:core:data`, `:core:common`, `:feature:onboarding`, `:feature:shell`, Fas 5, sdk37)

0.9.0 "Till hands" höjer telefonappens `targetSdk` från 36 till 37 (`gradle/libs.versions.toml`,
läses av `tandem.android.application`, `tandem.android.library` (testernas manifest och lint) och
`tandem.android.test` (`:smoke`, `:benchmark`)). compileSdk var redan 37. Källor: bara
developer.android.com ("Behavior changes: Apps targeting Android 17", "Behavior changes: all
apps", Android 17 release notes, "Local network permission", "Local Network Definition",
"Background audio hardening", "Restrictions on orientation and resizability are ignored",
"Network security configuration", "Handle configuration changes", Wear OS 7 "Behavior changes")
och Google Play-hjälpens sida om target API-krav, lästa 2026-11-15.

### Klockan stannar på target 36

`:wear` sätter `targetSdk = wearTargetSdk` (36) i `wear/build.gradle.kts`. Skäl: Google Play kräver
API 35 av Wear OS-appar (31 augusti 2026), Wear OS 7 är byggt på Android 17 och skulle med target 37
stänga det lokala nätverket för klockans egen synk (klockan har ingen skärm för att fråga
`ACCESS_LOCAL_NETWORK`), och ett röktest på en Wear-emulator ingår inte i 0.9.0. Klockan följer
ändå alla ändringar för alla appar nedan (ljudet: klockans larm låter genom sin notiskanal, alltså
spelas av systemet). Höjs när klockan
kan fråga om behörigheten och testas på Wear OS 7.

### Ändringar för appar med target 37

| Ändring | Rör Tandem? | Var | Vad som gjordes |
|---|---|---|---|
| **Lokalt nätverk kräver `ACCESS_LOCAL_NETWORK`** (behörighetsgruppen "Enheter i närheten"; utan den blockeras TCP/UDP till lokala adresser, TCP bara tidsgräns) | **Ja**: en egen Tandoor hemma (192.168.x.x, `tandoor.local`) | `:core:network`, `:core:data`, `:feature:onboarding`, `:feature:shell`, manifestet | Se "Lokalt nätverk" nedan. |
| Storskärm (sw ≥ 600 dp): `screenOrientation`, `resizeableActivity`, `min/maxAspectRatio`, `setRequestedOrientation` ignoreras, Android 16:s undantag borta | Nej | – | Inga lås finns (kontrollerat i alla manifest och i koden). Kokläget (`CookLayout`: PHONE, SHORT_WIDE, två rutor) och köksskärmen anpassar sig efter fönstret, inte efter orienteringen. |
| Aktiviteter startas inte om för `keyboard`, `keyboardHidden`, `navigation`, `touchscreen`, `colorMode` och dockläge (`recreateOnConfigChanges` för det gamla) | Nej | `MainActivity` (Compose) | Compose läser `LocalConfiguration`; inget byggs om vid omstart. Inget `recreateOnConfigChanges`. Röktestet kör med hårdvarutangentbord. |
| Bakgrundsljud: med target 37 krävs en förgrundstjänst med "while-in-use", **utom** för `USAGE_ALARM` med exakta larm | Ja, larmets reservljud | `core:timer` `TimerRingingService` | Inget att ändra: tjänsten spelar bara när larmnotisen inte kan låta, med `USAGE_ALARM`, och sideload har alltid exakta larm (`USE_EXACT_ALARM`) och tjänsten `systemExempted`. Uppläsningen (`AndroidStepSpeaker`, `USAGE_ASSISTANT`) och "Höj volymen" sker bara medan kokläget syns. Se även "alla appar". |
| Certificate Transparency på som standard | Nej (oförändrat) | `network_security_config.xml` | Basinställningen litar på användarens CA:er (`src="user"`, plan 5.5), och då stänger Android CT-kontrollen för den inställningen (regel 2 i dokumentationen). Medvetet: en Tandoor bakom en egen CA har inga CT-loggade certifikat. Röktestets CA (`@raw`) räknas likadant. |
| Encrypted Client Hello (ECH) på som standard | Nej | – | Bara om nätverksbiblioteket stöder ECH (OkHttp via plattformens TLS); annars skickas ECH GREASE, som servrar ignorerar. Ingen `<domainEncryption>`. |
| `MessageQueue` utan lås | Nej | – | Ingen reflektion i `MessageQueue` i appen; röktestet använder UiAutomator, inte Espresso. |
| `static final`-fält går inte att ändra med reflektion | Nej | – | Ingen sådan kod (sökt `setAccessible`/`getDeclaredField`). |
| Widgetuppdateringar med för stora bitmappar kastar `IllegalArgumentException` | Nej | `:feature:widgets` | Glance-widgetarna använder bara vektorresurser (`ImageProvider(R.drawable…)`), inga bitmappar. |
| Lösenord döljs helt vid fysiskt tangentbord | Nej | inloggningen | Systeminställning; Tandems fält följer den. |
| SMS-OTP fördröjs | Nej | – | Tandem läser inga SMS. |
| Bakgrundsstarter via `IntentSender` (BAL), `MODE_BACKGROUND_ACTIVITY_START_ALLOWED` | Nej | – | Inga `IntentSender`/`ActivityOptions`; notisernas `PendingIntent` startas av ett tryck. Helskärmslarmet går genom notisens full-screen intent (systemet). |
| Inbyggda bibliotek via `System.load` måste vara skrivskyddade | Nej | – | Bara `System.loadLibrary` från APK:n (ML Kit). |
| Kontakter (CP2): PII-kolumner och strikt SQL | Nej | – | Tandem läser inga kontakter. |
| `setContentCaptureEnabled(false)` verkar inte längre | Nej | – | Används inte. |
| `BluetoothSocket.read()` ger −1 | Nej | – | Ingen Bluetooth (klockan går genom Data Layer). |
| NPU kräver `FEATURE_NEURAL_PROCESSING_UNIT` | Nej | `:feature:scan` | ML Kit använder inte NPU direkt; inget att deklarera. |
| Strängare storlek på egna notisvyer | Nej | `core:timer` nedräkningens `RemoteViews` | Liten vy med text och `Chronometer`, inga bilder. |

### Ändringar för alla appar (oavsett target)

| Ändring | Rör Tandem? | Vad som gjordes |
|---|---|---|
| Bakgrundsljud kräver synlig aktivitet eller en förgrundstjänst som **inte** är `shortService` | Delvis | Play-bygget **utan** exakta larm kör larmtjänsten som `shortService`; på Android 17 tystas då reservljudet (bara när larmnotisens kanal är tystad) medan appen inte syns. Larmnotisens eget ljud spelas av systemet och påverkas inte. Mer → Behörigheter och kokläget varnar redan när exakta larm saknas eller larmkanalen inte låter (B5). Sideload (hushållets bygge) har alltid exakta larm. |
| Minnesgränser per app (`MemoryLimiter:AnonSwap`) | Nej | Köksskärmens tretimmarstest i CI letar läckor; inget att ändra. |
| SMS-OTP (WebOTP) | Nej | – |
| `usesCleartextTraffic` ska bort i en framtida version | Nej | Används inte; `network_security_config.xml` förbjuder klartext. |
| Implicita URI-rättigheter för `ACTION_SEND`/`ACTION_IMAGE_CAPTURE` försvinner i Android 18 | Nej | Tandem delar bara text (`EXTRA_TEXT`: recept, inköpslista, logg); bilderna som skickas till importen tas emot, inte skickas. |
| Högst 50 000 nycklar i Keystore | Nej | Ett fåtal nycklar (huvudnyckeln som skyddar Tinks nyckelring). |
| Loopback mellan profiler blockeras | Nej | Röktestets falska Tandoor kör i samma profil. |
| Tangentbordets synlighet återställs inte efter rotation | Litet | Efter en rotation på inloggningen måste man trycka i fältet igen. Ingen ändring (ingen `stateAlwaysVisible`: tangentbordet ska inte tvingas fram). |
| Pekplatta med pekarfångst | Nej | – |
| Bluetooth-omparning | Nej | – |

**Inget nytt i Android 17** (kontrollerat, inget att göra): förgrundstjänsttyper, exakta larm och
`USE_FULL_SCREEN_INTENT` (timrarna och helskärmslarmet beter sig som på 16), `PendingIntent`-
mutabilitet och exporterade komponenter (oförändrade sedan 12/14; geofence-intentet är explicit
och `FLAG_MUTABLE` för Play-tjänsterna), edge-to-edge och prediktiv bakåt (tvingande redan med
target 35/36, appen hanterar insets), JobScheduler/WorkManager-kvoter, urklipp,
tillgänglighetstjänster (bara nya händelser för CJKV-inmatning i `TextView`) och inloggningsuppgifter.

### Lokalt nätverk (`ACCESS_LOCAL_NETWORK`)

Android 17 räknar som lokalt: ett nät med broadcast (wifi, Ethernet; aldrig mobilnät eller VPN)
med IPv4 169.254/16, 100.64/10, 10/8, 172.16/12, 192.168/16, multicast och 255.255.255.255, och
IPv6 länklokalt, multicast och direktanslutna rutter; `.local`-namn kräver behörigheten redan för
uppslaget. DNS mot en lokal DNS-server (port 53) är undantagen. Utan behörighet **tar en
TCP-anslutning bara tidsgräns**, så Tandem avgör själv:

- **Reglerna** (`core:common` `LocalNetworkRules`, ren Kotlin, `LocalNetworkRulesTest`): Androids
  lista, plus två egna val: IPv6 ULA (fc00::/7) räknas som lokalt (hemma är det länkens prefix;
  att fråga en gång för mycket är billigare än en tyst tidsgräns), och 100.64/10 räknas **inte**
  när en VPN är aktiv (mesh-VPN:er delar ut sådana adresser och trafik genom VPN är inte lokal).
  Loopback är aldrig lokalt (röktestets `localhost`). Behörigheten gäller bara när **både**
  enheten kör Android 17+ **och** appen har target 37+ (`enforced`).
- **Vakten** (`core:network` `LocalNetworkGuard`, på telefonen `AndroidLocalNetworkGuard`):
  behörigheten från paketmanagern, adresserna från systemets uppslag och det aktiva nätets
  direktanslutna rutter (`ConnectivityManager`, bara wifi/Ethernet; därför deklarerar
  `core:network` `ACCESS_NETWORK_STATE`). Loggar aldrig värdnamn eller adresser.
- **Interceptorn** (`LocalNetworkInterceptor`, ytterst i `TandemHttpClients.create`, alltså i API-,
  import- och bildklienterna): blockerar **aldrig** själv (en felaktig "lokal" får inte stoppa en
  server som en VPN når) utan gör om ett **misslyckat** anrop till `TandemError.LocalNetworkDenied`
  när behörigheten saknas och värden är lokal. Tandems egna fel, TLS-fel (också på en annan rutt)
  och avbrutna anrop lämnas orörda; värden slås bara upp efter ett fel. Klockan
  (`TandemHttpClients.create` utan vakt) och tester har `LocalNetworkGuard.None`.
- **Felet** `TandemError.LocalNetworkDenied` räknas som `isConnectivityProblem`: offline-läget och
  den sparade datan visas, kretsbrytaren och felräkningen rörs inte (inget nådde servern),
  diagnostiken skriver `LocalNetworkDenied`, utkorgen `local-network-denied`. Texten
  ("Tandem får inte använda ditt lokala nätverk … Tillåt den i Mer → Behörigheter") finns i
  `core:ui` `TandemErrorText`.
- **Introt** (`OnboardingViewModel`, `ServerStep`): Anslut frågar först
  `LocalNetworkAccess.needsPermission(adress)` (`core:data`, värden läses som proben läser den,
  uppslaget på IO med högst 3 s). Behövs den visas `ServerCheck.NeedsLocalNetwork` (varför, och att
  Android kallar den Enheter i närheten) med **Tillåt**, som visar Androids dialog
  (`OnboardingEvent.RequestLocalNetwork`). Ja: proben som användaren startade fortsätter. Nej, eller
  "Fråga inte igen" (dialogen svarar direkt och behörigheten saknas fortfarande):
  `ServerCheck.Failed(LocalNetworkDenied)` med tipset (Behörigheter → Enheter i närheten → Tillåt)
  och **Öppna inställningar** (appens sida). Androids räknare för nekade frågor nollställs för den
  här behörigheten, så Tillåt kan visa dialogen igen. Ingen fråga vid första start, ingen fråga för
  en server på internet och ingen på Android 16 (där finns behörigheten inte).
- **Mer → Behörigheter**: raden **Lokalt nätverk** (bara när behörigheten finns, alltså Android 17
  med target 37), med läge, varför och knappen till appens sida i Androids inställningar, läst
  igen när sidan kommer tillbaka (`SystemSetting.localNetworkAllowed`).
- **Inkorgen för recept (Miniflux, bana rss):** samma sak för användarens Miniflux. Miniflux-klientens
  egen OkHttp-klient (`MinifluxModule`) får `LocalNetworkInterceptor`; `LocalNetworkDenied` blir
  `InboxProblem.LOCAL_NETWORK` (före regeln "nås inte") med egen text i inkorgen; Mer → Inkorg för
  recept frågar `LocalNetworkAccess.needsPermission` vid **Anslut** innan nyckeln skickas, visar
  varför med **Tillåt** (Androids dialog; ja ansluter direkt) och efter ett nej **Öppna
  inställningar** (`InboxSettingsViewModelTest`, `InboxScreenTest`).
- **Inloggning och kontroll av servern** efter introt (inloggningssteget, kontoväxling, serverns
  statuskontroll, synken i bakgrunden) visar `LocalNetworkDenied` med samma text om behörigheten
  dras tillbaka. Lägga till en server går genom introts serversteg och frågar där.
- **Tester:** `LocalNetworkRulesTest` (alla intervall, mappade IPv4-adresser, VPN, rutter, `.local`,
  namn som pekar hem), `LocalNetworkInterceptorTest` (bara ett misslyckat lokalt anrop utan
  behörighet byter fel; egna fel, TLS och lyckade anrop orörda; ytterst i den delade klienten),
  `DefaultLocalNetworkAccessTest` (värden ur adressen, inget uppslag med behörighet eller på
  Android 16, hängande uppslag ger upp), `OnboardingViewModelTest` (fråga före proben, ja, nej,
  "fråga inte igen", internet, Android 16, nej under proben), `FeaturePermissionsTest` (raden visas
  bara när den lästs, öppnar appens sida) och `LocalNetworkPermissionTest` (Robolectric på SDK 37
  läser behörigheten, på SDK 36 ingen rad).

### CI

- **Enhetstester** kör som standard på Robolectric **SDK 36**, fast apparna har target 37
  (`config/robolectric/robolectric.properties`, `sdk=36`, som `AndroidCommon` lägger i varje
  Android-moduls testresurser). Robolectric 4.17 stöder 37 (`android-all-instrumented` 17 finns),
  men på 37 föll den första körningen (PR-körning 43713571634): Compose ui-test 1.12 drar in
  Espresso 3.5.0, vars händelseinjektion anropar den dolda `InputManager.getInstance()` som API 37
  inte har (`NoSuchMethodException` i varje Compose-test), Roborazzi 1.76.0 kunde inte fånga en
  View på 37, och alla referensbilder är tagna på 36 (en ny nivå hade krävt att alla spelas in
  igen). Tester av Android 17-beteende ber själva om 37 med `@Config(sdk = [37])` (annoteringen
  vinner över filen), t.ex. `LocalNetworkPermissionTest`. Höj standarden när Compose drar in
  Espresso ≥ 3.7.0 och Roborazzi fångar på 37, och spela då in referensbilderna på nytt.
  Inga nya referensbilder i banan: raden Lokalt nätverk syns bara när den lästs, och de
  befintliga skärmbilderna har den inte.
- **Röktestet** kör på Googles stabila API 37-avbild `system-images;android-37.0;google_apis;x86_64`
  (`api-level: "37.0"` i `smoke.yml`; SDK:n kallar API 37 "37.0"), båda skärvorna, i stället för
  API 36. Röktestets falska Tandoor ligger på `localhost` (loopback, inte lokalt nät), så ingen
  behörighetsfråga dyker upp. `benchmark.yml` mäter kvar på API 36 (jämförbara siffror över tid).
  Android 17:s fotoväljare (`com.google.android.photopicker`) håller ett enkelval markerat tills
  man trycker Klar (texten ligger i ett barn till knappen) och visar kortet "Choose cloud media
  app" ovanför rutnätet; `Gallery.pickNewest` bekräftar med Klar och tar aldrig en ruta med text
  (sju test föll annars, körning 43715639040). Första gröna körningen på API 37: 43719012975
  (`OK (14 tests)` + `OK (32 tests)`). En gång (43722023151, skärva 2) gav tryck på Logga in i
  `PhaseSDrinkSmokeTest.drinkPairedOffline…` ingen inloggning (bara `server-settings` i
  FakeTandoors logg); omkörd grön utan ändring. Kommer det igen: undersök tryckets timing efter
  serversteget, inte Android 17.
<!-- /Fas 5 sdk37 -->

<!-- Fas 5 funktioner -->
## App Functions (`:app`, `:core:sync`, `:core:data`, `:core:model`, `:core:datastore`, `:feature:shell`, `:feature:shopping`, Fas 5, funktioner)

Plan §8.7 ("App Functions (alfa) så att en assistent kan 'lägga till mjölk på listan'"), §5.5 (inga
tredjepartsanrop, låset), §5.4 (inget extra mot servern), §4.5 (inget serverspecifikt). "Klart när" står
i "Fas 5 – läge". En assistent på telefonen (en app som systemet låter köra App Functions, t.ex.
Gemini) hittar Tandems funktioner i systemets register och anropar dem; Tandem svarar från samma
repositorier som skärmarna, offline först, och varje ändring går genom utkorgen.

**Biblioteket.** `androidx.appfunctions:appfunctions` + KSP-kompilatorn `appfunctions-compiler` (och
`appfunctions-testing` i testerna), **1.0.0-beta01** (2026-10-21): den nyaste versionen som är minst två
veckor gammal (rc01 kom 2026-11-04). Drar med `androidx.appsearch` 1.1.0 och Guava (R8 krymper).
**Android 16 (API 36) och senare:** `AppFunctionService` finns bara där; på Android 14–15 binder systemet
aldrig tjänsten och funktionerna finns inte (sidan Mer → Assistenten säger det och switchen går inte
att använda). Tjänsten är `@RequiresApi(36)` och manifestet `tools:targetApi="36"`; appens minSdk är kvar 34.

**Av som standard (beslut, plan §5.5 och Fas 5-regeln "allt i bakgrunden är av").** Funktionerna
lämnar inköpslistan, matsedeln och receptnamn till en annan app, som kan skicka dem vidare till sin
egen molnmodell; Tandem gör aldrig ett sådant anrop själv. Därför är **"Låt assistenten använda Tandem"
av** tills användaren slår på den, och funktionerna är deklarerade `isEnabled = false`, så en assistent
inte ens ser dem som användbara förrän dess. Ingen avvikelse från planen (planen säger inget om standard).

### Funktionerna

Id:t är `casa.moller.tandem.assistant.BaseTandemAppFunctionService#<namn>` (klassen med
`@AppFunctionServiceEntryPoint`; KSP genererar tjänsten `casa.moller.tandem.assistant.TandemAppFunctionService`
och schemat `assets/tandem_app_functions.xml`). Beskrivningen assistenten läser är funktionens KDoc
(engelska); appens beskrivning med ordningen mellan funktionerna står i `res/xml/assistant_app_metadata.xml`
(`appfn:instructions`, manifestets `android.app.appfunctions.app_metadata`).

| Funktion | Parametrar (utelämnad = värdet efter `=`) | Svar | Gör |
|---|---|---|---|
| `addToShoppingList` | `text: String`, `amount: Double? = null`, `unit: String? = null`, `listName: String? = null` | `AddedToShoppingList(items: List<ShoppingListItem>, listName: String?)` | Lägger till som Handlas "Lägg till": `ShoppingInput.splitItems` ("mjölk, bröd, 6 ägg" = tre varor), Tandoors tolk online och den lokala per vara annars, `ShoppingRepository.addAll` (utkorgen). `amount`/`unit` ersätter tolkens värden och går bara för **en** vara. `listName` = en av hushållets namngivna listor (skiftläge spelar ingen roll); utan = ingen namngiven lista, som Handla utan vald lista |
| `getShoppingList` | `listName: String? = null` | `List<ShoppingListItem>` (`food`, `amount?`, `unit?`, `note`, `lists`, `buyLater`, `waitingToSync`) | Det som är kvar att köpa (avbockat utelämnas), "köp senare" sist, högst 200 |
| `getMealPlan` | `date: LocalDate? = null` | `MealPlanForDay(date, meals: List<PlannedMeal>)` (`title`, `mealType`, `time?`, `recipeId?`, `servings`, `note`) | Dagens måltider (telefonens dag) eller den angivna dagens, i måltidstypernas ordning; "ikväll" = middagen i dagens svar |
| `searchRecipes` | `query: String`, `maxResults: Int = 0` | `List<RecipeSummary>` (`id`, `name`, `totalMinutes?`, `rating?`) | Receptlistans offline-sökning (FTS i Room, aldrig nätet, ingen last på servern), 1–25, 0 = 10 |
| `openRecipe` | `recipeId: Long`, `cookMode: Boolean = false` | `PendingIntent` | Öppnar receptet eller kokläget i appen: en explicit intent till `MainActivity` med `FLAG_IMMUTABLE` (core:ui `AppOpenIntents`, samma väg som widgetarna); är appen låst kommer låsskärmen först |

Inga funktioner tar bort, bockar av eller ändrar något befintligt.

**Kontrollerna, i den här ordningen** (`core:data` `AssistantActions`, implementerad i `core:sync`
`DefaultAssistantActions`), med felet assistenten får (`AssistantErrors`, meddelanden på engelska som
assistenten återger med egna ord):

| Avslag (`AssistantRefusal`) | När | `AppFunctionException` |
|---|---|---|
| `TURNED_OFF` | "Låt assistenten använda Tandem" av | `AppFunctionDisabledException` |
| `LOCKED` | appen låst och "Tillåt assistenten när appen är låst" av | `AppFunctionPermissionRequiredException` |
| `NOT_LOGGED_IN` | ingen inloggad och inte demoläge (också återställningsläget) | `AppFunctionPermissionRequiredException` |
| `READ_ONLY` | bara skrivning: gäst i utrymmet (#42) | `AppFunctionNotSupportedException` |
| `SAFE_MODE` | bara skrivning: säkert läge (ändringen skulle vänta osänd) | `AppFunctionNotSupportedException` |
| `NOTHING_TO_ADD`, `AMOUNT_FOR_SEVERAL_ITEMS`, `INVALID_AMOUNT`, `EMPTY_QUERY` | fel indata | `AppFunctionInvalidArgumentException` |
| `LIST_NOT_FOUND` (nämner listorna som finns), `RECIPE_NOT_FOUND` | finns inte | `AppFunctionElementNotFoundException` |
| `NOT_SAVED` | telefonens lagring felade | `AppFunctionAppUnknownException` |

**Demoläget** svarar från demodatabasen och skickar inget (testat). Läsning fungerar för gäster och i
säkert läge.

### Delarna

| Del | Fil | Innehåll |
|---|---|---|
| Typerna | `core/model/assistant/Assistant.kt` | `AssistantSettings(enabled, allowWhenLocked)` (båda av), `AssistantRefusal`, `AssistantResult` (`Done`/`Refused`), `AssistantShoppingItem`, `AssistantAddition`, `AssistantMeal(Day)`, `AssistantRecipe` |
| Inställningen | `core/datastore` `PreferencesSettingsStore` (`assistant_enabled`, `assistant_when_locked`), `core/data` `AssistantSettingsRepository` + `DefaultAssistantSettingsRepository` | i `AppSettings.assistant`, eget block |
| Låset | `core/data/assistant/AssistantLockCheck.kt` | `suspend fun contentAllowed()`; bunden i `core/sync/di/AssistantModule.kt` till Lås appens `AppLock.unlockedWithinTimeout()` (frågas vid varje anrop: låset av, eller upplåst inom låsets tid). "Tillåt assistenten när appen är låst" står **bredvid låset** på Mer → Lås appen (`AppLockSettingsScreen`, bara när låset och assistenten är på; `AppLockSettingsViewModel` läser och skriver den genom `AssistantSettingsRepository`) |
| Tolkningen | `core/data/shopping/ShoppingInput.kt` | flyttad från feature:shopping: `splitItems`, `parse` (tolken, annars lokalt per vara), `draft`; `ShoppingViewModel` och `ShoppingGrouping.splitItems` använder den |
| Åtgärderna | `core/sync/assistant/DefaultAssistantActions.kt` | kontrollerna ovan, sedan `ShoppingRepository`/`IngredientParser`/`MealPlanRepository`/`RecipeRepository` |
| Tjänsten | `app/.../assistant/BaseTandemAppFunctionService.kt`, `AssistantFunctionTypes.kt`, `AssistantErrors.kt`, `AssistantHost.kt` | funktionerna och deras `@AppFunctionSerializable`-typer; tjänsten hämtar `AssistantActions` från applikationen (`AssistantHost`, `TandemApplication` via en Hilt-`Provider`), så testerna kör den med en fake utan Hilt |
| Systemets läge | `app/.../assistant/AssistantFunctionStates.kt` | startas i `TandemApplication.onCreate`: följer inställningen och sätter funktionerna `APP_FUNCTION_STATE_ENABLED` / `DEFAULT` (= av) i systemet, bara det som skiljer, bara på API 36+; ett fel loggas (funktionerna vägrar ändå när inställningen är av) |
| Manifestet | `app/src/main/AndroidManifest.xml` | tjänsten (`exported`, `android.permission.BIND_APP_FUNCTION_SERVICE`, `android.app.appfunctions.AppFunctionService`, egenskaperna `android.app.appfunctions.schema` och `.v2` = `tandem_app_functions.xml`) och `android.app.appfunctions.app_metadata` |
| Sidan | `feature/shell/assistant/` (`AssistantSettingsScreen` + `AssistantSettingsViewModel` + `AssistantPage`, `AssistantSettingsKey`, `strings_assistant.xml`) | Mer → Inställningar → **Assistenten** (raden sist i gruppen, "Av"/"På: …"): "Låt assistenten använda Tandem", med Lås appen på en ruta om assistenten får svar när appen är låst (och var det ändras), vad assistenten kan och aldrig kan göra, gäst ("bara läsning"), demoläge, och under Android 16 "Kräver Android 16" med switchen avstängd |

### Pröva på en telefon (Android 16+)

Gemini och andra assistenter anropar bara appar som Google har släppt in i sin förhandsversion
(developer.android.com, "AppFunctions": privat förhandsversion), så det enklaste är adb mot telefonen
(debug-bygget heter `casa.moller.tandem.dev`, release `casa.moller.tandem`):

```sh
# 1. Mer → Assistenten → "Låt assistenten använda Tandem" på (loggad in eller i demoläget).
adb shell cmd app_function list-app-functions --package casa.moller.tandem
adb shell cmd app_function execute-app-function --package casa.moller.tandem \
  --function 'casa.moller.tandem.assistant.BaseTandemAppFunctionService#addToShoppingList' \
  --parameters '{"text": "mjölk"}'
adb shell cmd app_function execute-app-function --package casa.moller.tandem \
  --function 'casa.moller.tandem.assistant.BaseTandemAppFunctionService#getMealPlan' --parameters '{}'
```

"mjölk" ska stå på Handla direkt (också i flygplansläge, "väntar på synk") och i Tandoor när telefonen
har nät. Med inställningen av svarar systemet att funktionen är avstängd.

**Tester:** `DefaultAssistantActionsTest` (core:sync, Robolectric, riktiga repositorier i
`SyncTestGraph` mot den tillståndsfulla Tandoor-faken i formerna från 2.6.13 och 2.7.1: "mjölk" genom
utkorgen till servern, tolkningen som "Lägg till", mängd/enhet, av, låst och "Tillåt när låst",
utloggad, återställning, gäst, säkert läge, låset genom appens egen bindning (`AssistantModule`) mot
`FakeAppLock`, bara obockade varor, demoläget med namngivna listor,
matsedel och receptsökning utan nät), `TandemAppFunctionsTest` (:app, `AppFunctionTestRule` på
Android 16: den **genererade** metadatan med namn, parametrar, obligatoriska och beskrivningar, schemat
i `assets/`, av som standard och av/på i systemet med inställningen, varje funktion genom
`AppFunctionManager` med sina argument och svarstyper, `openRecipe` och ett datum direkt på tjänsten,
varje avslag som rätt undantag direkt på tjänsten (testregeln i `appfunctions-testing` 1.0.0-beta01
svarar aldrig på en körning vars funktion kastar, så avslagen anropas på den genererade tjänsten;
funktionerna byter inte tråd, eftersom ett undantag ur `withContext(Dispatchers.IO)` aldrig nådde
anroparen under Robolectric), tjänsten i det sammanslagna manifestet bara för systemet),
`PreferencesSettingsStoreTest` (av tills vald, överlever omstart), `AssistantSettingsTest` (ViewModel
och Compose), `AssistantScreenshotTest` (ATF och referensbilder `shell/assistant_*`: telefon stående
och liggande, surfplatta i båda orienteringarna, mörkt, svenska, teckenstorlek 2, av/på/låst/under
Android 16/gäst/demo, Mer med raden), `AppLockSettingsTest` och `AppLockScreenshotTest` (switchen
bredvid låset; nya referensbilder `shell/lock_phone_on_assistant_light*`, låssidans övriga bilder
oförändrade), röktestet `Phase5FunktionerSmokeTest` (de fem funktionerna
publicerade av den minifierade appen, av = inget läggs till, på i Mer → Assistenten = "mjölk" hos servern).

**Kvar:** **BEHÖVER ENHET** (ägaren): adb-kommandona ovan på en telefon med
Android 16+, och en assistent när Google släpper in fler appar.
<!-- /Fas 5 funktioner -->

<!-- Fas 5 klocka -->
## Klockan (`:wear`, `:core:watch`, `:core:watchlink`, `:feature:shell`, Fas 5, klocka)

Plan §7 #33, §3.1 ("Andra klienter får egna, smalare tokens"), §8.7 och B15 (Samsung Galaxy Watch 4
och senare). Tre moduler: `:core:watchlink` (ren Kotlin: sökvägar, nyttolaster, tokenregler),
`:core:watch` (telefonens sida, Hilt) och `:wear` (Wear OS-appen). Inget nytt Room-schema (telefonen
är kvar på 6): kopplingen ligger i en egen DataStore-fil, klockans lista i en JSON-fil.

**Beslut.**

| Fråga | Beslut |
|---|---|
| minSdk på klockan | **34 (Wear OS 5)**, samma som telefonen, så de delade modulerna inte behöver `overrideLibrary`. Galaxy Watch 4 och senare har fått Wear OS 5 (One UI 6 Watch); Pixel Watch likaså |
| UI | Compose för Wear OS med **Wear Material 3 1.7.1** (stabil sedan 2026-10-07), Tandems mörka färger på svart; `ScalingLazyColumn` (vridkronan rullar som standard) utan krympning och tonning vid kanterna, så varje rad är 48 dp och läsbar (ATF) |
| DI på klockan | ingen Hilt: `WearGraph` i `TandemWearApplication`, så core:networks Hilt-moduler aldrig behövs |
| Klockans token | `POST /api/access-token/` med telefonens token, `scope` `read write`, 90 dagar; förnyas av telefonen 30 dagar före (vid appstart med klockan i närheten); `WatchTokenPolicy` |
| Transport | bara `MessageClient` (meddelanden och förfrågningar med svar), aldrig `DataItem` (sparas och kan gå via molnet); token bara till en nod med `isNearby` |
| Gäster | erbjuds inte: Tandoor nekar en gästs avbockning, så klockan vore en lista som inte går att bocka av (kontraktstestet registrerar vad en gästs token får) |
| Konto | ett per klocka, det aktiva vid kopplingen; byter man konto står "Klockan hör till ett annat konto" tills man kopplar igen |
| Utan Play-tjänster | `DataLayerException` → `WatchAvailability.UNAVAILABLE`, raden i Mer syns inte |
| Signering | samma `applicationId` (`casa.moller.tandem`) och nyckel som telefonen: debug `.dev` med `app/debug.p12`, release med samma miljövariabler, torrkörning `.dryrun`; versionen läses ur `app/build.gradle.kts` |

**Protokollet (`:core:watchlink`).** `WatchLink`: förmågorna `tandem_wear` (klockan) och `tandem_phone`
(telefonen), sökvägarna `/tandem/wear/pair|unpair|status` (förfrågningar telefon → klocka med
`PairReply`/`WatchStatusReply`), `/tandem/timers` (meddelande telefon → klocka, `TimerMirror`),
`/tandem/timers/request` (förfrågan klocka → telefon) och `/tandem/timer/action` (meddelande klocka →
telefon, `TimerAction`). JSON med `ignoreUnknownKeys` och `protocol = 1`; `WatchCredentials.toString`
redigerar token. `WatchLinkTest`.

**Telefonen (`:core:watch`).**

| Del | Innehåll |
|---|---|
| `DataLayer` / `PlayDataLayer` | noder, förmågan `tandem_wear` (`FILTER_REACHABLE`), förfrågan och meddelande; Play-fel → `DataLayerException` |
| `WatchTokens` / `TandoorWatchTokens` | skapa (läser klartext och id ur 201, maskerad token = fel) och ta bort (404 = redan borta) med telefonens token; varje begäran går genom synkens skydd (`RequestGuard` i `:core:data`, `DefaultRequestGuard` på `SyncGuard` i `:core:sync`, fix-08): inte medan kontots token nekas, servern blockerar (403) eller stryper (429), och i bakgrunden inte medan kretsbrytaren är öppen; svaret registreras som i `RemoteCaller` |
| `DefaultWatchRepository` | `state` (session, behörighet, koppling, upptäckt), `pair` (blockerad → `NOT_ALLOWED`; ingen klocka i närheten → `NO_WATCH` utan att skapa token; klockan nekar → token tas bort direkt), `unpair` (servern först, sedan klockan; utan servern raderar klockan sin egen), `maintain` (kontot borta → klockan raderar sin token när den nås, `revokeOnWatch`; förnyelse som **bakgrundsbegäran**, och efter en förnyelse som inte lyckades ingen ny förrän `RENEW_RETRY` = 6 h gått, sparat i `renewTriedAtEpochMillis` så också i en ny process; fix-08) |
| `WatchTimerMirror` | `TimerController.timers` + kopplingen → `TimerMirror` till den kopplade klockan (debounce 250 ms); `act` kör `stopRinging`/`cancel` |
| `PhoneWearListenerService` | `@AndroidEntryPoint`; tar emot `TimerAction` och svarar på `timers/request` |
| `WatchLinkStarter` | startas i `TandemApplication`: spegeln, och `maintain` 10 s efter start och vid varje kontoändring |

core:timer sätter bryggtaggen `TandemNotificationIds.TIMER_BRIDGE_TAG` på timernotiserna; klockan
undantar den taggen (`BridgingManager`), så timrarna inte syns två gånger, medan telefonens övriga
notiser bryggas som förut.

**Mer → Klockan (`:feature:shell`).** `WatchKey` (en Mer-sida, detaljrutan på surfplatta),
`WatchPage` med `RouteWatchPage` (två `WatchViewModel`, raden och sidan) och `NoWatchPage` (standard
i `ShellScaffold`, så skalets befintliga tester och referensbilder är oförändrade; `TandemShell`
skickar `RouteWatchPage`). Raden visas bara när `WatchState.showInMore` (en klocka hittad eller en
koppling finns). Sidan: vad klockan gör, klockan eller varför ingen, kopplingen med konto och
nyckelns giltighet, Koppla klockan / Koppla igen, Koppla från klockan, Leta igen, guiden
(docs/WEAR.md) och vad som skickas vart; demo, gäst och utloggad visar bara varför. Ett serverfel
står kvar som kort, resultaten som snackbar. Strängar i `strings_watch.xml` (en/sv).

**Klockan (`:wear`).**

| Del | Innehåll |
|---|---|
| `KeystoreCredentialsStore` | token krypterad med AES-256-GCM under en Keystore-nyckel i `noBackupFilesDir`; en förlorad nyckel = inte kopplad |
| `WearStateStore` / `WearState` | listan, utkorgen (`pending`: id → önskat läge, sista trycket vinner, två tryck som tar ut varandra skickar inget), butikerna, vakten, timrarna; skrivs före publicering |
| `WearSync` | utkorgen först (en `bulk` per läge), sedan listan högst var 2:a minut (eller tvingad), butikerna var 6:e timme; `WearGuard` före och efter |
| `WearGuard` | 401/403 från Tandoor → `signedOut`, ingen fler begäran förrän ny koppling; 429 → vänta `Retry-After` (1 min–2 h, annars 5 min); övriga fel 5 min fördubblat till 2 h; inget nät räknas aldrig |
| `WorkManagerSyncScheduler` / `WearSyncWorker` | engångsjobb med nätkrav (`tandem.wear.sync`, och `tandem.wear.sync.later` för en paus), inget periodiskt. Utan kontakt med servern (`Offline`, också "connection refused") försöker jobbet igen med uttrycklig backoff 30 s (30 s, 1, 2, 4 min, `WearSyncRetry`) och planerar sedan ett nytt försök om 15 min, i stället för WorkManagers fördubbling upp till 5 h; ett tryck, appstart eller rutan ersätter ett jobb som väntar ut ett nytt försök (`policyForNow`), ett planerat eller körande jobb behålls (fix-08) |
| `WatchPairing` / `WatchListenerService` | svarar på telefonens förfrågningar; ett annat konto eller en annan server tömmer listan, en förnyad token behåller den och utkorgen |
| `WearTimers` / `AndroidTimerNotifier` | spegeln, äldre meddelanden ignoreras; pågående aktivitet (`OngoingActivity`, kanalen `timer_ongoing`) och larm (`timer_alarm`, Stoppa, att svepa bort larmet stoppar det också); `POST_NOTIFICATIONS` frågas från knappen vid timrarna |
| `WearShoppingList` | raderna med `ShoppingMerge` (samma enhet läggs ihop; klockan har inga omräkningar), butikens gångordning, "köp senare" dolt, avbockat sist |
| `ShoppingTileService` | rutan: antal, tre första varorna, nästa timer; tryck öppnar listan; ber om synk när listan är äldre än 2 min |
| `ShoppingScreen` / `WearViewModel` | tillstånden laddar, inte kopplad, logga in igen, listan med status (uppdaterad, offline, paus, väntande) |

**Tester.** `WatchLinkTest` (protokollet, tokenregeln), `ModuleGraphRulesTest` (regel 6),
`WearSyncTest` (avbockning offline som når servern när klockan har nät, sammanslagen rad = en `bulk`,
första nekade token stoppar allt, 429, fördubblad paus, listan högst var 2:a minut, butikerna var
6:e timme, inget utan koppling), `WatchPairingTest` (tokenutbytet som Data Layer levererar det),
`WearTimersTest`, `WearShoppingListTest`, `ShoppingTileTest`, `WearViewModelTest`,
`ShoppingScreenScreenshotTest` (liten rund, stor rund, fyrkantig; lista, svenska, största
textstorleken 1,24, timrar + offline, inte kopplad, logga in igen, tom; ATF på varje),
`DefaultWatchRepositoryTest` (tokenutbytet genom en låtsad Data Layer vars klocka svarar som
klockappen), `TandoorWatchTokensTest` (HTTPS MockWebServer), `WatchScreenshotTest` (telefon i alla
tillstånd, ljust, mörkt, svenska, teckenstorlek 2, liggande, Mer med raden, surfplatta i båda
orienteringarna; ATF), `WatchScreenTest` och `Phase5WearTokenContractTest` (`fas5/wear`).

**Inget röktest i emulatorn.** Röktestet tog då omkring 41 av 50 minuter (sedan 0.8.0 två
emulatorer, se "Release-röktest"), och en Wear-emulator behöver en egen bild. I stället: release.yml kontrollerar att Wear-APK:n är signerad med samma nyckel,
och röktestets befintliga Mer-steg kör `RouteWatchPage` i den minifierade appen utan klocka (raden
syns inte). Förslag till integrationen: se publicApi i banans rapport.

**Kvar (behöver enhet):** en riktig klocka med telefonen avstängd (bocka av i butiken, servern får det
när klockan har nät), pågående aktivitet och larm på urtavlan, rutan, vridkronan.
<!-- /Fas 5 klocka -->

<!-- Fas 5 integration-09 -->
## Integration av Fas 5 (0.9.0)

Banorna sdk37, rss, las och funktioner kom till main var för sig (se raderna i "Fas 5 – läge");
integrationen (`fas5/integration-09`) kontrollerade att de håller ihop, lade till ett billigt
röktestscenario och satte versionen. Med 0.9.0 är Fas 5 klar, utom två recept sida vid sida i
kokläget (beslutet "flikar på alla bredder" i "Kokläget i Fas 5" står kvar tills ägaren bestämmer sig
efter köksprovet). Inte heller med: förnyelse av klockans token i bakgrunden och vad som händer med
klockan vid kontobyte (öppna beslut), och ett Wear-röktest på en emulator.

**Kontrollerat utan ändring (banorna hade redan kopplat ihop sig):**

| Koppling | Var | Bevis |
|---|---|---|
| App Functions ↔ Lås appen | `AssistantModule` (`:core:sync`) ger `AssistantLockCheck` från `AppLock.unlockedWithinTimeout()`; `DefaultAssistantActions` frågar före varje funktion, efter "avstängt" och före inloggning, gäst och säkert läge; `openRecipe` ger en `PendingIntent` som öppnar låsskärmen först | `DefaultAssistantActionsTest` (alla fem funktionerna vägrar `LOCKED`, och svarar med "Tillåt assistenten när appen är låst"), `AppLockSettingsTest` (valet syns bara när låset och assistenten är på) |
| Inkorgen ↔ kontot | `RecipeInboxSchedule` är en `AccountRemovalHook` (`RecipeInboxModule`): nyckeln, valen och inläggen glöms före att kontot tas bort, också ett sparat konto som inte är aktivt; `retainOnly` vid nästa start tar det som blev kvar | `RecipeInboxRepositoryTest.disconnectingAndTheAccountsRemovalForgetEverything`, `AccountIsolationTest` (`inbox_entry` i `deleteAccountData`) |
| Lokalt nätverk ↔ Miniflux | `MinifluxModule` lägger `LocalNetworkInterceptor` i Miniflux-klienten; inkorgens inställningar frågar `LocalNetworkAccess.needsPermission` innan nyckeln skickas | `InboxSettingsViewModelTest`, `InboxScreenTest` (sdk37-banans block) |
| Lås appen ↔ larm, widgetar, ruta, klocka, bakgrund | Larmskärmen är en egen aktivitet med `showWhenLocked`; widgetarna och rutan visar "Låst – öppna Tandem"/"Låst"; WorkManager, påminnelser och klockan hålls aldrig av låset | `AppLockSurfacesTest` (det sammanslagna manifestet), `WidgetStatesTest`, `WidgetSessionTest` |

**Mer och inställningarna.** Under Inställningar står, sist och i den ordningen, Matsedeln i
kalendern, Påminnelse nära butiken, Inkorg för recept och Assistenten; Lås appen har en egen rubrik
Säkerhet under dem; Behörigheter har raden Lokalt nätverk (bara Android 17+). Inkorgen och
assistenten finns också där de används (Recepts verktygsrad, Idag; telefonens assistent), låset på
låsskärmen. **Gäster och demoläget** följer samma regel som i 0.8.0: det som skriver till servern
(inkorgens import, assistentens "lägg till") är inte för gäster, som får läsa; demoläget har en
inbyggd inkorg och svarar assistenten från demodatabasen, utan nät; låset gäller alla lägen. Inga
nya notiskanaler (ingen bana behövde en), Room schema 7 (bara banan rss), inga nya referensbilder i
integrationen.

**Röktestet.** `Phase5TillHandsSmokeTest` (shard 1, som hade den kortare körningen, 16 min 49 s mot
18 min 2 s på main 43776747628) i demoläget: Recepts inkorgsknapp, demoinlägget "Blueberry
pancakes", förhandsvisningen och **Importera** öppnar importens granskning med inläggets adress
(demoläget säger att en länk behöver en server); Mer → Inkorg för recept ("Not in demo mode"), Mer →
Assistenten och Mer → Lås appen, som på emulatorn (utan skärmlås) visar "The phone has no screen
lock"; inget anrop till servern. Det prövar att inkorgen, låssidan och assistentsidan överlever R8
och hänger ihop i Mer. En inkorg mot en falsk Miniflux genom import till en falsk Tandoor (banan rss
föreslog det) behöver ett `recipe-from-source`-svar och en falsk Miniflux över röktestets CA; den
vägen bevisas av `InboxViewModelTest` (två tryck genom importens ViewModel) och
`MinifluxContractTest`. Låset påslaget på emulatorn behöver en skärmlåskod och systemets
kodskärm, som skulle låsa emulatorn för de andra klasserna i samma shard; det är inte byggt.

**Version:** versionCode 11, versionName 0.9.0; klockappen läser båda raderna ur
`app/build.gradle.kts` och får samma (`wear/build.gradle.kts`, se "Integration av Fas 5 (0.8.0)").
`CHANGELOG.md` `[0.9.0] – 2026-11-15`; `[Unreleased]` är tom. docs/ROADMAP.md: Fas 5 klar utom två
recept sida vid sida. docs/RELEASE.md: Miniflux contract hör till "grönt" före en tagg, och de nya
behörigheterna (`ACCESS_LOCAL_NETWORK`, `USE_BIOMETRIC`) nämns i release-texten.

**Tandoor 2.7.3 (släppt 2026-11-15 16:42 UTC, efter banornas kontraktskörningar).** En
säkerhetsrelease; Contract och Tandoor-bevakningen är röda för `latest`/2.7.3 sedan dess (också på
andra grenar), oberoende av 0.9.0. Fakta som skiljer från baslinjen i Fas 2: `PUT
/api/recipe/{id}/shopping/` svarar **500** (receptet till inköpslistan, med och utan måltid och med
0 portioner), en gäst får 400 "You do not have the required permissions to create food" när en post
skapar ett nytt livsmedel (tidigare 201), 403-texten för gästens `bulk` är ny, och receptböckerna har
fältet `filter_id`. Utrett och hanterat i banan komplettering-09, se "Tandoor 2.7.3
(komplettering-09)"; 2.7.3 står i `TandoorVersionTable.TESTED` sedan 2026-11-16 (ägarens beslut).

**Kvar (behöver enhet):** inkorgen mot ägarens egen Miniflux med riktiga receptbloggar (banan rss);
fingeravtryck/pinkod, ett ringande larm medan appen är låst och widgetarnas platshållare på en riktig
startskärm (banan las); App Functions på en telefon med Android 16+ (`adb`-kommandona i "App
Functions"; Gemini anropar ännu bara appar i Googles förhandsprogram, banan funktioner); en Tandoor
på hemnätverket med en Android 17-telefon (banan sdk37).
<!-- /Fas 5 integration-09 -->

<!-- Fas 5 komplettering-09 -->
## Tandoor 2.7.3 (komplettering-09; `contract-tests`, `:core:sync`, `:core:network`)

Tandoor 2.7.3 (säkerhetsrelease 2026-11-15) gjorde Contract `latest` och Tandoor-bevakningen röda.
Ägaren bestämde en egen bana. Fakta: `api-schema/fixtures/2.7.3/FACTS.md` (alla kontraktsklasser,
Contract 43802306408); "Klart när" står i "Fas 5 – läge".

**500:an är ett fel i Tandoor, ingen ny semantik.** `PUT /api/recipe/{id}/shopping/` med
ingrediens-id svarar Djangos HTML-sida "Server Error (500)". Commit a4f91e5 ("fix shopping sub
endpoint ingredient filter") filtrerar id:na till en `values_list`-QuerySet av heltal, och
`RecipeShoppingEditor._add_ingredients` gör bara om en *lista* till Ingredient-objekt och läser
sedan `x.food` på ett heltal. Avsikten (bara ingredienser i recept användaren får se) är en
behörighetskontroll; svaret är ett ohanterat undantag. Oförändrat på Tandoors `develop`
2026-11-16; inget ärende uppströms fanns. **Appen anropar inte vägen** (`used-endpoints.txt`):
"Lägg på listan" gör listreceptet och en post per ingrediens (`ShoppingPayloads`). Därför väntar
appen inte på 2.7.4. Ett ärende uppströms skulle skrivas från ägarens GitHub-konto och är inte
skickat; ägaren avgör (texten står i banans rapport).

**Kontraktstesterna.** `TandoorRelease` (contract-tests) läser serverns `version`, och
`Phase2ContractTest.expectedFor` / `PhaseSContractTest.expectedFor` lägger till releasernas
skillnader ovanpå `EXPECTED`:

| Mängd | Gäller | Förväntan |
|---|---|---|
| `SINCE_2_7_3` | 2.7.3 och senare (också `latest`) | gästens post med nytt livsmedel 400, `shopping.guest.create.foodRefusedAsMessages` true (meddelandelista på `food`) |
| `WITH_BROKEN_RECIPE_SHOPPING_PUT` | 2.7.3 och senare (`recipeShoppingPutBroken`; till 2026-12-07 exakt 2.7.3) | PUT 500, inga poster, `listRecipe.viaAppRoute` true; den andra PUT:en skickas inte |
| `noHouseholdIsAServerError` | 2.7.3 och senare (till 2026-12-07 exakt 2.7.3) | lagerplats utan hushåll 500 (2.7.1: 400) |

När PUT:en inte gav några poster gör Fas 2 listreceptet på appens sätt (`listRecipeTheAppsWay`),
så att `PATCH` av portionerna och `DELETE` (som appen använder) prövas också på 2.7.3: samma
värden som 2.7.1. De två felen gällde först **exakt** 2.7.3, så att körningen skulle bli röd när
2.7.4 kom; båda finns kvar till 2.7.9, och sedan 2026-12-07 gäller de från 2.7.3 (se "Tandoor
2.7.4–2.7.9"). En release som rättar dem gör körningen röd igen. `BookWritesContractTest` skickar "Vill laga"-
boken som appen nu gör (filterobjektet och `filter_id`) mot alla versioner.

**Klienten.**

- `NestedCreateRefusal` (`:core:sync`, engine): från 2.7.3 kräver Tandoor gruppen `user` för ett
  nytt livsmedel, en ny måltidstyp och en ny lista, också inbäddat. Gästen får 400 med nekandet
  som en lista med meddelanden på fältet (`{"food": ["…"]}`), inte som fältfel inne i objektet
  (`{"food": {"name": ["…"]}}`, som `ErrorClassifier.fieldErrors` behåller som JSON-text).
  `OutboxSender.handleFailure` behandlar en sådan 400 på ett fält som skickades som objekt som en
  403-nekad skrivning: FAILED `forbidden`, rollen läses om, utkorgen stannar, inloggningen står kvar.
  Formen, aldrig den lokaliserade texten. Appen skriver aldrig som gäst; det gäller en rad som
  väntade medan rollen ändrades.
- Receptböcker: 2.7.3 gjorde `filter` skrivskyddad och skriver med `filter_id` (ett objekt med id
  översätts fortfarande). `RecipeKeywordsOutboxHandler` skickar "Vill laga"-boken med båda;
  äldre versioner bortser från det okända fältet. `RecipeBookDto.filterId` läses, och
  `BookMappers` använder det när objektet saknas.
- De andra nya `_id`-fälten (`default_meal_type_id`, `ai_default_provider_id`, `household_id`)
  skriver appen inte; en lagerplats skickas med hushållet som `{id, name}` och, sedan 2026-12-07,
  `household_id` (2.7.9 översätter inte längre objektet, se "Tandoor 2.7.4–2.7.9").

**Fixturer och bevakning.** `api-schema/fixtures/2.7.3/` (samma upplägg som 2.7.1, utan
`scaling-golden.json` som är identisk), `DtoFixturesTest.everySuccessfulJsonFixtureOfTandoor273…`
(`RecipeBookDto.filter_id` finns bara i 2.7.3:s inspelningar och undantas för de äldre). De 57
skillnaderna mot 2.6.13 står granskade i `contract-tests/watch/reviewed-changes.json` under raden
"2.7", så bevakningen bara säger "released but not in TandoorVersionTable.TESTED: 2.7.3". Sedan
banan handla flaggade bevakningen också "observed facts changed in latest (6)" varje natt: contract.yml
checkar bara ut webbens källkod för en riktig releasetagg, så `fas5.handla.web.*` saknas för `latest`.
`report.py` jämför inte längre de nycklarna för en flytande tagg (`FLOATING_TAGS`); releasen som
`latest` pekar på finns alltid i matrisen under sin egen tagg och jämförs fullt.

**2.7.3 i `TESTED` (ägarens beslut 2026-11-16):** med alla kontraktsklasser gröna mot 2.7.3 och
bevakningen utan ogranskade skillnader står `TandoorVersion(2, 7, 3)` i `TandoorVersionTable.TESTED`
(`CapabilitiesTest` och `CompatibilityTest` har 2.7.3 som testad och 2.7.4 som otestad; testerna
av säkert läge i `:core:sync` använder 2.7.4). En 2.7.3-server skickar alltså skrivningar som
vanligt.
<!-- /Fas 5 komplettering-09 -->

<!-- underhall/tandoor-279 -->
## Tandoor 2.7.4–2.7.9 (underhåll 2026-12-07; `contract-tests`, `contract.yml`, `:core:sync`)

Tandoor-bevakningen var röd varje natt från 2026-11-18 (2.7.4). Från 2026-11-24 (2.7.7) föll bara
Fas 0, men det dolde resten av sviten. Allt körde på samma SHA, så orsakerna låg uppströms:

- **Fas 0, inloggningsgränsen** (2.7.7, uppströms 69db66b5 "tweaked rate limits"):
  `ACCOUNT_RATE_LIMITS["login"]` gick från 3/m/ip till 5/m/ip. `Phase0ContractTest` väntar sig 5
  från 2.7.7, annars 3 (`allauthLoginsPerMinute`); takten i testet stannar på 3. Appen gör aldrig om
  en inloggning och påverkas inte.
- **En röd fas dolde resten.** Stegen efter Fas 0 som skapar tokens, hushåll och utomstående, och
  Fas 1, 2, S, 3 och Fas 4:s rester, saknade `!cancelled()`: de hoppades över, och klasserna som
  saknade sin token (`@EnabledIfEnvironmentVariable`) hoppade över sig själva i stegen som körde,
  så de såg gröna ut. Golden-tabellen föll då på en saknad katalog. Nu körs alla steg med
  `!cancelled()`, och `golden.mjs` säger att Fas 1:s inspelningar saknas.
- **Förvaringsplatsens hushåll** (2.7.9, uppströms b6f8e583): `InventoryLocationSerializer`
  översätter inte längre `household {id}` till `household_id`, och webbens redigerare skickar
  `householdId`. Med bara objektet blir en ny plats 500 (hushållet är NOT NULL). Det var ett fel i
  appen, som inte märktes eftersom 2.7.9 kör i säkert läge: `PantryLocations.householdFields`
  skickar nu båda, i `POST inventory-location/` och i den nästlade platsen i lagerposternas skrivningar
  (`PantrySyncTest.aNewLocationAlsoNamesItsHouseholdById` mot `FakePantryTandoor.householdOnlyById`).
  `PhaseSContractTest` skapar platserna på samma sätt och prövar objektet ensamt
  (`inventoryLocation.createObjectOnly`: 201, från 2.7.9 500).
- **Fas 2** (2.7.9, GHSA-r966-7v5h-6rm2): bara bokens ägare får lägga till recept; en medlem som
  boken delas med får 404 (`SINCE_2_7_9`). Appen lägger bara till i egna böcker. PUT
  `recipe/{id}/shopping/` (500) och lagerplatsen utan hushåll (500) gäller från 2.7.3.

`reviewed-changes.json` ("2.7") har 2.7.9:s skillnader, granskade mot appen.

**2.7.5–2.7.9 i `TESTED` (ägarens beslut 2026-12-08):** bevakningen grön mot 2.7.9 och `latest`
utan ogranskade skillnader (körning 47995825504), och Contract grön mot 2.7.5–2.7.8 (körning
47995821095). `TandoorVersionTable.TESTED` har `(1..3)` och `(5..9)` för 2.7 på en rad (som
`discover.py` läser; raden är undantagen från ktlint med `@Suppress("ktlint")`). **2.7.4 är otestad med flit:** ett
nästlat fält som skickas som null (ingrediens utan enhet, matsedelspost) ger 500 där
(`'id' in None` i `cookbook/serializer.py` `to_internal_value`, rättat i 2.7.5 med `elif data[f]:`),
så Fas 1 blev röd från receptet och framåt. En 2.7.4-server kör i säkert läge, som 2.7.0.
`CapabilitiesTest` och `CompatibilityTest` har 2.7.4 och 2.7.10 som otestade; testerna av säkert
läge i `:core:sync` använder 2.7.10.
<!-- /underhall/tandoor-279 -->

## Utkorgen vid serverfel och "Skicka ändå" (underhåll 2026-12-08; `:core:sync`, `:core:data`, `:core:ui`, `:feature:shell`)

**Serverfel på en rad (`OutboxSender`, `OutboxBackoff`):** en 5xx som inte är 502/503/504 gäller
raden, inte servern. Raden står kvar som PENDING med `attempts` och felkoden (`markRetry`) och hålls
undan i minnet (`OutboxBackoff`, nyckel databas + rad-id): 1 min efter första försöket, sedan ×4 upp
till 6 h (`SyncSchedule.OUTBOX_SERVER_ERROR_*`). Det som väntar på raden väntar redan enligt
`OutboxDao.READY` (`depends_on`, en äldre rad för samma objekt och temp-id:n via `depends_on`), så
`nextReadyRows` och `nextReadyBatch` hoppar bara över de undanhållna raderna och resten skickas.
Två egna serverfel i samma tömning avslutar den (RETRY), och en tömning med undanhållna rader kvar
svarar RETRY så att WorkManager kommer tillbaka. Efter 6 försök (`OUTBOX_SERVER_ERROR_ATTEMPTS`)
blir raden och det som beror på den FAILED med `http-5xx`, men bara i en tömning där någon annan
skrivning gick fram. Raderna tas inte bort: de står kvar som nekade ("serverfel") i Mer → Diagnostik
(`OutboxHealth`), räknas i `pendingChanges` (varningen vid utloggning) och följer med i "Exportera
ändringar" (`RoomPendingChangesExporter`: `state` FAILED, `lastError` `http-500`). 502/503/504 och
nätverksfel avslutar tömningen som förut, och kretsbrytaren gäller som förut. Inget Room-schema
ändrades: väntetiden ligger i minnet, så efter en omstart försöks raden en gång direkt
(`attempts` är sparat). Tester: `ServerErrorOutboxTest` (2.6.13 och 2.7.1), `OutboxBackoffTest`.

**"Skicka ändå" (`ServerAccount.sendAnywayVersion`):** i säkert läge för en otestad version inom
det stödda intervallet (`VersionAssessment.allowsSendAnyway`: QUEUE_PAUSED och 2.6.0 ≤ v < 2.8.0)
kan användaren skicka utkorgen ändå. Valet sparas i det krypterade kontot som versionen det gäller
(`SessionRepository.setSendAnyway`), nollas när `refreshServerInfo` ser en annan version och
behålls vid ny inloggning till samma konto och version. `ActiveSource.Remote.writePolicy` blir SEND
bara när versionerna är lika (`WritePolicy.withSendAnyway`); DISABLED och äldre versioner påverkas
aldrig. I UI:t: kortet på `SafeModeInfoScreen` (`SendAnywayState`: risktext, "Skicka ändå…" och en
bekräftelsedialog där "Behåll säkert läge" är primärknapp och "Skicka ändå" sekundär; "Tillbaka
till säkert läge" när det är valt), bannerns text, och "Skicka först"
i utloggningsdialogerna. Tester: `SendAnywayTest`, `DefaultAccountRepositoryTest`,
`ShoppingSyncTest.sendAnywaySendsTheHeldChangesOnlyForItsVersion`, `ShellViewModelTest`,
`ShellScaffoldTest`, `ServerStatusScreenshotTest` och ATF.
<!-- /underhall/utkorg -->

<!-- Fas 5 integration-08 -->
## Integration av Fas 5 (0.8.0)

Banorna klocka, kalender och butik kom till main var för sig (se raderna i "Fas 5 – läge");
integrationen (`fas5/integration-08`) lade till det som behövdes för att de ska hålla ihop, delade
röktestet på två emulatorer och satte versionen.

**Kontot tar med sig det som hör till det (`AccountRemovalHook`, `:core:data`).** Banorna lämnade
tre saker kvar när ett konto loggades ut eller togs bort: klockans token gällde tills klockan nåddes
nästa gång, kalenderlänkens `mealplan`-token gällde i upp till ett år, och den lokala kalendern visade
nästa kontos matsedel om ett annat sparat konto tog över. Nu körs varje `AccountRemovalHook`
(Hilt-mängd, `@Multibinds` i `DataModule`) i `DefaultAccountRepository.removeAccount` **före** att
kontot och dess token tas bort, med kontots token i minnet, oavsett vad användaren valde för kontots
egen token (de andra tokenerna skapade Tandem alltid själv). Krokarna körs sida vid sida i ett
`supervisorScope` med `NonCancellable`, högst `TIME_LIMIT_MILLIS` = 10 s tillsammans; en krok som
fallerar eller hänger stoppar varken de andra eller utloggningen. `DefaultAccountRepository` får dem
genom en `Provider`, eftersom krokarnas moduler själva läser sessionen därifrån.

| Krok | Modul | Gör |
|---|---|---|
| `DefaultWatchRepository` | `:core:watch` | tar bort klockans token på servern med kontots token (`TandoorWatchTokens.delete`, 404 = borta) och sparar `revokedOnServer`; `maintain` ber sedan klockan bara tömma sig (`UnpairRequest(revoke = false)`), och "Koppla från" går inte till servern igen. Offline står bandets väg kvar: klockan tar bort sin egen token när den nås (`revokeOnWatch`) |
| `MealCalendarLinks` | `:core:sync` | återkallar länkens token och de som väntar på att återkallas (`DELETE /api/access-token/{id}/` genom `RemoteCaller`, med ett eget `TandoorApi` för kontot, så också ett sparat konto som inte är aktivt); raden i `sync_state` följer sedan kontots data. Offline gäller tokenen tills den går ut eller tas bort i Tandoor |
| `MealCalendarSchedule` | `:core:sync` | visar kalendern det aktiva kontots matsedel slås valet av och kalendern tas bort (först av, så att en väntande skrivning inte skriver något), också när ett annat sparat konto tar över; ingen token behövs |

Geofencerna behövde ingen krok: valet och platserna är redan per konto (`StoreReminderStore`), så
registreringen följer nästa aktiva konto och tar bort allt utan konto. "Rensa appdata" kör inga
krokar (allt tas bort på telefonen, inget nät). Tester: `DefaultAccountRepositoryTest` (krokarna får
kontots token innan det tas bort, också för ett annat sparat konto och utan återkallelse; en krok som
hänger eller kastar), `DefaultWatchRepositoryTest` (token borta på servern först, klockan töms utan
egen begäran; offline den gamla vägen; ett annat konto rörs inte), `MealCalendarLinksTest` (båda
tokenerna återkallas med kontots token; inget anrop utan länk) och `MealCalendarScheduleTest`.

**Kontrollerat utan ändring.** Mer: Klockan står bland funktionerna (raden syns bara med en klocka
eller en koppling), Matsedeln i kalendern och Påminnelse nära butiken står sist under Inställningar;
båda finns också där de används (Veckans meny, butiksvalet på Handla). Gäster och demoläget följer
samma regel i alla tre: det som skriver till servern med en egen token (klockans avbockningar,
länkens token) är inte för gäster, det som bara läser eller stannar i telefonen (den lokala
kalendern, påminnelsen) får gäster använda, och demoläget gör ingenting av det (ingen koppling,
ingen kalender, inga geofences, inget nät). Inga nya notiskanaler (klockan använder `timer_ongoing`/
`timer_alarm`, påminnelsen `shopping`), ingen ändring av Room (schema 6), inga nya referensbilder.

**Röktestet på två emulatorer.** Se "Release-röktest", "Två emulatorer". Inga nya scenarier: banorna
lade till `Phase5KalenderSmokeTest` och `Phase5ButikSmokeTest`, och ett Wear-röktest (bandets förslag)
behöver en egen emulatorbild och ett eget jobb; det är inte byggt.

**Version:** versionCode 10, versionName 0.8.0. Klockappen läser båda raderna ur
`app/build.gradle.kts` (`wear/build.gradle.kts`) och får samma versionCode och versionName som
telefonen; ändra inte radernas form. De installeras på olika enheter och uppdateras var för sig
(telefonen med Obtainium, klockan med `adb`, docs/WEAR.md), så samma versionCode krockar inte. Får
appen en gång en Play-listning med båda formfaktorerna behöver klockan en egen versionCode-serie.
`CHANGELOG.md` `[0.8.0] – 2026-11-14`; `[Unreleased]` är tom. docs/RELEASE.md beskriver klockans APK.

**Kvar (behöver enhet):** klockan med telefonen avstängd, pågående aktivitet och larm på urtavlan,
rutan (banan klocka); kalendern i Samsung Kalender och Google Kalender, prenumerationen (banan
kalender); påminnelsen inom 200 m en gång per besök och batteriet under en dag (banan butik).
Behörighetssidan under Mer listar ännu inte plats och kalender (banorna kalender och butik).
<!-- /Fas 5 integration-08 -->

<!-- Fas 5 fix-08 -->
## Granskningen av 0.8.0 (fix-08)

Rättelser efter granskningen av 0.8.0 och det som stod kvar från 0.7.0 (`fas5/fix-08`). Ett test per
beteende; inga nya notiskanaler, ingen ändring av Room (schema 6) eller `TandoorVersionTable.TESTED`.

| Fynd | Rättelse | Test |
|---|---|---|
| Plats av och på medan appen lever lade inte in geofencerna igen: `PROVIDERS_CHANGED`/`MODE_CHANGED` når aldrig en manifestmottagare (target 26+), och `Wanted` i `StoreReminderSchedule` ändras inte av en tappad uppsättning | `LocationSettingWatcher` (mottagare för `MODE_CHANGED_ACTION` i körning och ON_START) följs medan en butik bevakas; påslagen plats → `registrar.sync(force = true)`, förgrunden med platsen på → `sync()`; syncarna körs efter varandra (`collect`), så en tvingad avbryts aldrig. Ett sent `lost` (platsen redan på) registrerar om direkt. Platsaktionerna borta ur manifestet, se "Påminnelse nära butiken" | `StoreReminderScheduleTest` (fyra fall), `StoreReminderRegistrarTest` (`lost` efter påslagen plats), `StoreReminderReceiversTest` |
| Klockans token (`POST`/`DELETE /api/access-token/`) gick förbi `SyncGuard`, och förnyelsen vid varje processtart kunde skicka just de 403 skyddet finns för | `RequestGuard` (`:core:data`) med `DefaultRequestGuard` (`:core:sync`, `SyncModule`): `check` före, `record` efter, som `RemoteCaller`. `WatchTokens.create/delete` tar konto-id och `background`; `maintain` förnyar i bakgrunden och väntar `RENEW_RETRY` (6 h) efter ett misslyckande | `TandoorWatchTokensTest` (hålls tillbaka utan begäran, svaret registreras), `DefaultWatchRepositoryTest` (bakgrund, 6 h) |
| Klockans avbockningar kunde vänta timmar efter att servern gick att nå igen (WorkManagers backoff upp till 5 h, `KEEP` behöll jobbet) | `setBackoffCriteria(EXPONENTIAL, 30 s)`, högst `MAX_RETRIES` = 4 nya försök, sedan `syncLater(15 min)`; `syncNow` utan `force` läser jobbets läge (utan att blockera) och ersätter ett som väntar ut ett nytt försök | `WearSyncRetryTest` |
| 0.7.0: en "Påminn:"-rad skriven i anteckningen ersattes av påminnelsefältets text, och måltidens rad flyttades sist när anteckningen ändrades | `MealReminderNote.merge` (`:core:domain`): handskrivna rader står kvar, fältets rad hamnar aldrig efter en handskriven (den räknas), måltidens rad står kvar före texten den stod före eller efter texten den stod efter, annars sist; dess övriga dolda påminnelserader följer med | `MealReminderNoteTest`, `PlanMealViewModelTest` (båda fallen; det gamla fallet med raden först väntar nu raden kvar först) |
| 0.7.0: ett recept med form större än `MAX_DIAMETER` (240 mm) hoppade till 200 och fastnade | `PanScaling.maxDiameter(original)` = max(200, receptets form) i `current`, `larger`, `smaller` och `canIncrease` (`PanState`, `CookPan`) | `PanScalingTest`, `RecipeDetailPanTest`, `CookPanViewModelTest` |
| 0.7.0: `CHANGELOG.md` `[0.7.0]` sa att inköpslistan inte räknar med formen, fast bygget 001b17bc gör det (posten låg i `[Unreleased]`, sedan i `[0.8.0]`) | posten "Inköpslistan i den form du valt" står i `[0.7.0]` under "Laga i köket", den inaktuella raden under "Kvar till senare" är borta; `[0.8.0]` utan posten | – |

**Om 0.7.0 taggas:** v0.7.0 är inte taggad. Bestämmer ägaren att tagga den görs det från en gren
`release/0.7.0` på 001b17bc med bara den rättade `CHANGELOG.md` (inga kodändringar; rättelserna ovan
av 0.7.0-koden kommer med 0.8.0 och står där under "Rättat"). Grenen är inte skapad.

**Behöver enhet (ägaren):** påminnelsen nära butiken med platsen av och på igen medan appen är i
bakgrunden; klockan som tappar kontakten med servern (till exempel servern nere en stund) och skickar
avbockningarna inom en kvart när den är tillbaka, direkt när appen öppnas.
<!-- /Fas 5 fix-08 -->

<!-- Enhetstest 2026-11-14 -->
## Enhetstest 2026-11-14 (Samsung Galaxy S21 FE, Android 16, svenska)

Första provet av 0.8.0 på en riktig telefon (360 × 780 dp, teckenstorlek 1,0), på `main` före
integrationens sista ändringar, byggt som `sideloadDebug` och `sideloadMinified`. Demoläget och
röktestets falska Tandoor användes; ingen riktig server, så synk mot Tandoor är inte prövad på
telefonen. Varje fynd rättades i en egen bana (`fas5/<bana>`), med tester i CI; det som bara kan
visas på en telefon står som enhetsprov i banans rad i "Fas 5 – läge".

**Fungerade utan fel på telefonen:**

- Larmen: en tystad larmkanal låter ändå och kokläget varnar; "+1 min" med släckt skärm väcker
  skärmen igen med ljud.
- Processdöd: en timer ringer i tid i en ny process efter att appen dödats i bakgrunden (stod
  tidigare som overifierat här).
- Handla: lägga på listan från Idag, ta bort receptet och Ångra, "Handla för veckan" två gånger i
  rad utan dubbletter, butiksläget med tänd skärm och "Dela som text", samma vara i två enheter på
  en rad.
- Recept: filtren och alla fyra sorteringar.
- Hemma: receptet som använder varor som snart går ut står först i Kan laga nu, och "Lägg det som
  saknas på listan" väljer bara det som saknas.
- Inte ett fel: räknaren överst på inköpslistan räknar bara dagens avbockningar och skiljer sig
  därför från "Avbockat (n)", som avsett.

**Fynd och vem som rättade dem:**

| Nr | Fynd | Bana | Se |
|---|---|---|---|
| B1 | Röststyrning på engelska avvisades: språket skickades utan land | rost | "Röst och uppläsning efter enhetstestet" |
| B2 | Ett språk som kan hämtas visades som "kan inte känna igen", med felpip | rost | dito |
| B3 | Telefonens igenkännare saknar svenska (beslut: "Båda vägarna") | rost | dito, "Ägarens beslut" |
| B4 | Två snabba stegbyten gick bara ett steg | kokvy | "Enhetstestet 2026-11-14: kokläget" |
| B5 | Efter Tyst → Larm tändes inte skärmen och ingen varning visades | larm | "Enhetstestet 2026-11-14: larmen" |
| B6 | En ringande timer hamnade under varningskortet, Stopp syntes inte | kokvy | "Enhetstestet 2026-11-14: kokläget" |
| B7 | "Handla för veckan" dubblerade en måltid som lagts på listan från Idag | data | "Enhetstestet 2026-11-14: inköpslistan och Kan laga nu" |
| B8 | Första demostarten: Kan laga nu tomt och "Inget recept" tills omstart | data | dito |
| B9 | Med olåst telefon syntes larmet bara fyra sekunder | larm | "Enhetstestet 2026-11-14: larmen" |
| B10 | "Föregående" klipptes mitt i ordet | kokvy | "Enhetstestet 2026-11-14: kokläget" |
| B11 | Uppläsningen var tyst vid medievolym 0 utan att appen sa det | rost | "Röst och uppläsning efter enhetstestet" |
| B12 | Behörigheter saknade mikrofon, kalender och plats; "Ingen position" stämde inte | mer | "Enhetstestet 2026-11-14: Behörigheter, skärmläsaren och röktestet" |
| B13 | TalkBack sa "Stäng kalkylarket" om ytan bakom bottenark | mer | dito |
| B14 | Ljust navigeringsfält under den mörka larmskärmen | larm | "Enhetstestet 2026-11-14: larmen" |
| T1 | Röktestet gick inte att köra på en svensk Samsung utan lokal ändring | mer | "Release-röktest", "På en egen telefon" |
| T2 | Testlistans punkt om Live Update stämde inte för Samsung (egen nedräkningsnotis där) | larm | "Enhetstestet 2026-11-14: larmen" |

**Inte prövat i första omgången:** flygplansläge, rotation, större teckenstorlek (de tre prövades
i omgång 3 nedan), TalkBack i hela appen och byte av klockslag; rättningarna ovan behöver också
ett nytt varv på telefonen (se enhetsproven i respektive banas rad).

### Omgång 3

Samma telefon, nu inloggad mot en riktig Tandoor 2.6.13: flygplansläge, rotation, största text
och största skärmzoom (320 × 693 dp), TalkBack granskat i appens träd och i koden (ingen lyssnade).

**Fungerade utan fel på telefonen:**

- Offline: recept, timers, Klart! och ändringar på inköpslistan fungerar utan nät. Recept som inte
  är nedladdade är märkta och säger att de behöver nät; det nedladdade receptet visas med bild,
  ingredienser, steg och "Sparad version från …". När flygplansläget slogs av tömdes kön av sig
  själv inom några sekunder, och varje väntande ändring (en kokloggspost, nio nya listrader och tre
  avbockningar) nådde servern exakt en gång, utan dubbletter; en vara som tagits bort offline
  skickades aldrig. Kön stod kvar efter en omstart utan nät.
- Två timers utan nät med släckt skärm: skärmen väcks, båda ringer och larmet låter tills Stopp.
- Rotation: steget ("Steg 4 av 8"), båda timrarna och en öppen dialog "Justera tiden" med sitt
  värde finns kvar efter vridningen.
- Den automatiska granskningen av etiketter hittade inga tryckbara element utan etikett och inga
  tryckytor under 48 dp på Idag, Recept, receptvyn, Veckan och Handla.
- Inte fel: betyget visas som snittet av ens egna betyg avrundat till hela stjärnor; "A,2 B" utan
  mellanslag efter kommat är en vara (decimalkomma).

**Fynd och vem som rättade dem:**

| Nr | Fynd | Bana | Se |
|---|---|---|---|
| B18 | Offline-sökningens antal träffar trycktes ihop till en bokstav per rad | stortext | "Enhetstestet 2026-11-14: största text utanför kokläget" |
| B19 | "Offline" stod kvar i minuter efter att nätet kommit tillbaka (chipet, Idag, receptvyn) | offline | "Enhetstestet 2026-11-14, omgång 3: offlinemarkeringarna" |
| B20 | Kokläget i liggande läge på telefon: stegtexten klipptes bort | liggande | "Enhetstestet 2026-11-14, omgång 3: liggande läge, flikarna och kokrubriken" |
| B21 | Liggande läge på telefon: Mer hamnade utanför bild | liggande | dito |
| B22 | Största text: ord bröts mitt i eller kapades i receptvyn, listan, Idag och flikraden | stortext, liggande (flikarna) | båda avsnitten ovan |
| K1–K3 | Kokrubriken och timerraden bröt ord, "Föregående" i liggande läge, "0 s kortare" | liggande | "Enhetstestet 2026-11-14, omgång 3: liggande läge, flikarna och kokrubriken" |
| N1 | Sidan med "Ny dryck" hittades inte | offline | inget fel: Recept → chipet "Drycker" (rulla samlingsraden) → "Ny dryck"; se offlineavsnittet |
| B15 | Planera måltid på en server utan måltidstyper: den nya måltidstypen blev inte vald, och "Välj en måltidstyp" stod en skärmhöjd ovanför knappen | resten | "Enhetstestet 2026-11-14, omgång 3: de sent inkomna fynden" |
| B16 | Diagnostik visade "Inte mätt än" för starttiden efter fem kallstarter | resten | dito |
| B17 | En klar demotimer syntes i kokläget efter inloggning mot den riktiga servern | resten | dito |
| F1 | Idag sa "efter första synkningen" också efter synken, och raden Nya var tom | resten | dito, med definitionen av Nya |
| S1–S3 | Ägarens skärmbilder: Idags karusellrubrik hoptryckt bredvid "Alla recept", receptnamnet kapat bredvid "Byt recept", sökfältet borta med tangentbordet uppe | resten | dito |

**Inte prövat än:** TalkBack med någon som lyssnar (bråk, nytt steg, startad timer, larmskärmens
timernamn), två telefoner mot samma lista, surfplatta, klocka, ett riktigt butiksbesök, riktiga
streckkoder och kvitton, en egen AI-nyckel och jämförelse med webben. Rättningarna i omgång 3
behöver ett nytt varv på telefonen (enhetsproven i banornas rader).
<!-- /Enhetstest 2026-11-14 -->

<!-- Fas 5 resten -->
## Enhetstestet 2026-11-14, omgång 3: de sent inkomna fynden (`:feature:mealplan`, `:feature:home`, `:feature:recipes`, `:core:sync`, `:core:timer`, `:core:data`, `:app`, bana resten)

Fynden B15–B17 och F1 kom efter omgång 3 (testarens sammanfattning), S1–S3 från ägarens egna
skärmbilder. Banan `fas5/resten` rättar dem; "Klart när" står i raden "resten" i "Fas 5 – läge".
Inget Room-schema ändrades (telefonen stannar på 6).

| Fynd | Orsak | Rättelse | Test |
|---|---|---|---|
| B15: ny måltidstyp inte vald, "Lägg till i matsedeln" gjorde inget synligt | `createMealType` ger ett temporärt (negativt) id; när utkorgen skickat typen byter `completeCreate` id i tabellen, och formulärets val pekade då på ett id som inte fanns (`uiState` gjorde det till null). Felet "Välj en måltidstyp" stod vid valet, långt ovanför knappen | `MealPlanRepository.observeMealTypeId(id)` (standard: id oförändrat; `OfflineFirstMealPlanRepository` följer `IdRewriteDao.observeResolved`) och `PlanMealViewModel.followSentMealType` flyttar valet till serverns id. Offline sparas måltiden med det temporära id:t och väntar på typens CREATE som förut. `PlanMealUiState.failedSaves` räknar stoppade försök; sidan rullar då till första fältet som saknas (`planMealFieldIndex`, måltidstyp → recept → titel), fokuserar sökfältet eller titeln, och raden ovanför knappen (`PLAN_MEAL_SAVE_ERROR_TAG`, `liveRegion = Polite`) säger vad som saknas | `PlanMealViewModelTest` (utan måltidstyper → skapa → vald → skickad → fortfarande vald → sparad; offline; varje försök), `PlanMealRoundThreeTest` (rullar till måltidstypen, sökfältet fokuseras vid varje försök; skärmbilder telefon 360 dp svenska, mörkt, 320 dp i 2,0, liggande, surfplatta i båda lägena, ATF) |
| B16: starttiden "Inte mätt än" | `ColdStart` räknade bara en aktivitet som skapades innan ett meddelande som `Application.onCreate` postat på huvudtråden hann köras. Nyare Android startar uppstartens aktivitet först när appen rapporterat att `Application.onCreate` är klar (`finishAttachApplication`), så meddelandet kördes alltid först. Trolig orsak, läst i koden och Androids beteende; inte bevisad på telefonen | `ColdStartGate`: första aktiviteten i processen räknas om den skapas högst 2 s (`LAUNCH_GAP`) efter `Application.onCreate`. På Android 15+ läser `MainActivity` dessutom `ApplicationStartInfo` för den egna processen när första skärmen är ritad (på `ApplicationScope`, inte huvudtråden) och sparar inget om starten inte var en kall start för en aktivitet. Mätningen är som förut: begärd processtart → `reportFullyDrawn`, högst 30 s | `ColdStartTest` (kallstart mäts, bara första aktiviteten, process för bakgrundsarbete, gränsen, orimliga tider, `ApplicationStartInfo`-skälen). Att Diagnostik visar ett sparat värde täcks av `SettingsAndDiagnosticsTest` och Diagnostikens referensbilder |
| B17: demotimer i kokläget efter inloggning | Timrar sparas på enheten och överlever källbyten (`TimerController`); bara "öppna kokläget" kollade källan (`TimerSource.matches`) | `DemoTimerCleanup` (`:core:sync`, startas av `SyncStarter`): så fort den aktiva källan är något annat än demoläget (ett konto eller ingen) tas alla timrar med `sourceKey = TimerSource.DEMO` bort med `TimerController.cancelSource` – gående, ringande och klara, med larm, notiser och ringtjänst (`DefaultTimerController` gör det i en `mutate` efter att lagrade timrar lästs). Gäller också första källan i en process, så en demotimer från en tidigare process försvinner vid nästa start. Timerlistan, widgetarna och klockan följer kontrollern. Kontots timrar rörs inte | `DemoTimerCleanupTest` (demo → timrar, en klar → inloggning → bara kontots och den fria kvar; demo → intro; demotimer från tidigare process; ingen ändring medan källan laddas eller i demoläget) |
| F1 (a): "visas här efter första synkningen" också efter synken | Texten var fast | `home_empty_sections` bara när ingen synk lyckats (`HomeUiState.lastSynced == null` och inte demoläget), annars `home_empty_sections_synced`: "Här visas recept ni lagar, öppnar eller laddar ner, och de senast tillagda recepten i Tandoor" | `TodayRoundThreeTest` (före och efter, skärmbilder 360 dp och 320 dp i 2,0, ATF) |
| F1 (b): raden Nya tom efter synken | Nya var Tandoors `new`-flagga: recept skapade de senaste 7 dagarna (`new=true` sorterar bara, appen filtrerade på flaggan, FACTS "Fas 1 c"). På en server där alla recept är äldre var en tom rad alltså "rätt" enligt den gamla definitionen | Ny definition (nedan): `new=true&sort_order=-created_at&page_size=20`, utan filter på flaggan | `SyncEngineTest.nyaListsTheNewestRecipesAlsoWhenNoneWasAddedThisWeek` |
| S1: "Dina nedladdningar" hoptryckt bredvid "Alla recept" | `CarouselHeading` (`LabelRow`) gav rubriken minst halva raden, så den kunde brytas på två rader bredvid knappen | `minLabelShare = 1f`: knappen står bredvid bara när rubriken och underrubriken ryms på en rad var, annars under dem | `TodayRoundThreeTest` (360 dp svenska, mörkt, 320 dp i 2,0, ATF, `assertNoWordBreaks`) |
| S2: "…köttfärsgry…" bredvid "Byt recept" | `MediaRow` höll knappen bredvid så länge texterna fick 120 dp | Valt recept: `LabelRow(minLabelShare = 1f)` i texternas plats; "Byt recept" under namnet när namnet inte ryms på en rad bredvid | `PlanMealRoundThreeTest` (namnet utan ellips, knappen bredvid eller under; 360 dp, mörkt, 320 dp i 2,0, ATF) |
| S3: sökfältet rullades bort med tangentbordet uppe | Rutnätet rullade fältet ur bild, fokus och tangentbord blev kvar | `RecipeGrid` lyssnar på rutnätets `DragInteraction.Start`: medan sökfältet har fokus döljs tangentbordet och fokus släpps. Sökfältet rullas helt in i bild när det får fokus (`BringIntoViewRequester`) | `RecipeSearchKeyboardTest` |

**Raden Nya (definition från 0.8.0):** de senast tillagda recepten på servern, nyast först
(`created_at`), högst `SyncSchedule.HOME_SECTION_SIZE` (20), utan krav på att de lagts till nyligen.
`new=true` skickas fortfarande och lyfter Tandoors "nya" (yngre än 7 dagar) först, vilket ger samma
ordning; `sort_order=-created_at` ordnar resten (samma sortering som receptlistans "Nyast"). Planens
"Nya: `new=true`" (§3.3) säger inget om att raden ska vara tom utan nya recept; en tom rad direkt efter
första synken hjälpte ingen. Underrubriken heter nu "Senast tillagda i Tandoor". Demoläget har kvar
sina egna "nya" exempelrecept. Svar till ägarens fråga: med en server där alla recept är äldre än en
vecka var den tomma raden rätt enligt den gamla definitionen; med den nya visar den de 20 senast
tillagda.

**Skärmbilder:** nya `mealplan/*devicetest_plan_meal_save_error_*`, `mealplan/*devicetest_plan_meal_chosen_*`,
`home/*devicetest_today_heading_*` och `home/*devicetest_today_rows_empty_after_sync_*`. Avsiktligt
ändrade bilder står i banans rad.

**Behöver enhet (ägaren):** Planera måltid på en server utan måltidstyper (skapa → vald → spara);
Diagnostik efter några kallstarter; demoläge med en timer → logga in → ingen demotimer i kokläget,
timerlistan eller notiserna; Idag direkt efter första synken (Nya fylld, rätt text); rubrikerna på
Idag och valt recept på 360 dp; sökning under Recept med tangentbordet uppe.
<!-- /Fas 5 resten -->

<!-- Fas 5 komplettering-enhet -->
## Komplettering efter enhetstestet (`:core:sync`, `:core:designsystem`, `:feature:mealplan`, `:feature:shopping`, `contract-tests`, bana komplettering-enhet)

Luckor efter banorna för enhetstestet 2026-11-14 som går att rätta utan telefon. "Klart när" står i
raden "komplettering-enhet" i "Fas 5 – läge". Inget Room-schema ändrades (telefonen stannar på 6).

**Det instabila kalenderröktestet.** `Phase5KalenderSmokeTest.turningItOnPutsTheMealInThePhonesCalendar`
föll i första försöket på main två gånger (43615135520, 43658763487) med "Timed out after 20000 ms
waiting until the calendar removed". Loggen från 43658763487 visar `MealCalendarWorker` klar
00:54:58,9, alltså samtidigt som testet slog av valet: när valet slås på lägger schemat in det
periodiska arbetet, som körs direkt, läser matsedeln och skriver kalendern. Orsaken var ordningen i
`setLocalCalendar(false)`: först `PhoneMealCalendar.remove()` (under skrivlåset), **sedan**
`store.setEnabled(false)`. En skrivning som väntade på låset (arbetet, planföljaren efter 2 s,
"Uppdatera nu") fick låset mellan de två, såg valet fortfarande på och skapade kalendern igen; när
"av" sedan sparades fanns ingen som tog bort den, så den låg kvar för gott. Samma ordning fanns för
utloggning och demoläge i `MealCalendarSchedule`. Nu gör `PhoneMealCalendar.turnOff()` båda under
låset: "av" sparas först, sedan tas kalendern bort. En skrivning som redan har låset blir klar innan
kalendern tas bort, en som väntar ser "av" och skriver ingenting. Alla tre vägarna (brytaren,
utloggning/demoläge, `AccountRemovalHook`) går genom `turnOff`. Tidsgränsen i röktestet är
oförändrad. Test: `PhoneMealCalendarTest.aWriteThatComesInWhileTurningOffNeverBringsTheCalendarBack`
håller "av"-skrivningen i DataStore (`FakeMealCalendarStore.holdOff`) medan en skrivning kommer in.

**Raden Nya (F1).** Sedan banan resten frågar Idags rad Nya `GET /api/recipe/?new=true&sort_order=-created_at&page_size=20`
och visar svaret som det kommer. `Phase5NyaContractTest` (eget steg i `contract.yml`, inspelningar i
`api-schema/fixtures/<version>/fas5/nya/`, bevakningen jämför `fas5.nya`) skapar tre recept efter
varandra och låser att de kommer först, nyast överst, att hela listan är sorterad efter `created_at`
fallande, att det bakåtdaterade receptet från Fas 1-fröet (`new: false`) kommer efter alla nya, att
`page_size` gäller och att `sort_order=-created_at` ensam ger samma topp. Fakta i `FACTS.md`
"Fas 5: raden Nya".

**"Lägg till i matsedeln" vid största text.** Knappen på Planera måltid kapades till "Lägg till i
matsedeln (lörd…" vid teckenstorlek 2 på 320 dp. `TandemPrimaryButton` har fått `shortText`: ryms
inte etiketten på knappens två rader (mätt med `TextMeasurer` i den bredd knappen lämnar) visas den
kortare, och TalkBack läser den fulla. Planera måltid ger "Lägg till i matsedeln" utan dagen (dagen
står i formuläret). Regeln i docs/design/README.md "Textstorlek och radbrytning" (knappar som inte
ryms kortas i bestämd ordning). Test: `PlanMealRoundThreeTest.theSaveButtonIsNeverCutAtTheLargestText`
och `theSaveButtonKeepsTheDayWhenItFits`.

**Referensbilderna som varje inspelning skrev om.** Alla banor såg *Screenshots* skriva om åtta
`pantry/phone_pantry_*` och `books/phone_landscape_books_light`. Det är inte datum eller klocka:
testdatan har fasta datum (`SamplePantry.TODAY`), och två inspelningar på olika dagar och commits
(43637917638 och 43676697642) är byte för byte lika, liksom alla andra referensbilder mot de
incheckade. Bilderna var inspelade i oktober (0fd3c933, 904f3d3f) och skilde sig från dagens
inspelning med ett färgsteg i kanterna på ikonen och texten i de gula "går ut"-etiketterna (och en
enda pixel i böckerna). Det ryms i Roborazzis färgtolerans, så `pr.yml` var grönt och ingen checkade
in dem. De är nu inspelade på nytt, och *Screenshots* listar varje ändrad fil i sammanfattningen.

**Reglaget i påminnelsen nära butiken.** `StoreReminderSheet` använder `Slider(state = SliderState, …)`
i stället för den föråldrade värdebaserade varianten (material3 1.5.0-beta01). Tillståndet skapas med
`remember` och följer skärmens avstånd som den gamla varianten gjorde internt, så bilderna är
oförändrade och varningen borta.

**Ett till instabilt röktest.** Första röktestet på main efter sammanslagningen (43691546339) föll i
`Phase1bSmokeTest.offlineCookMode_twoTimersRingWhileLocked_klartIsSentOnceOnline`: kortet som
`findInList` hittade låg längst ned under den utfällda knappen "New recipe", och trycket i kortets mitt
öppnade receptredigeraren (bilden i `smoke-results-1`). `openRecipe` trycker nu i början av namnet
och lämnar redigeraren om den ändå öppnas. Den andra körningen på samma commit (43691573036) var grön.
<!-- /Fas 5 komplettering-enhet -->

<!-- Fas 5 rost -->
## Röst och uppläsning efter enhetstestet (`:feature:cook`, `:core:timer`, `:core:domain`, `:core:data`, rost)

Enhetstestet 2026-11-14 på en Samsung Galaxy S21 FE (Android 16, svenska) hittade fyra fel i
handsfree-rösten och uppläsningen (B1, B2, B3, B11). Banan `fas5/rost` rättar dem; se raden "rost" i
"Fas 5 – läge".

### Ägarens beslut 2026-11-14 (B3, "Båda vägarna")

Telefonens igenkännare i enheten (`createOnDeviceSpeechRecognizer`, på Samsung Android System
Intelligence) har inget svenskt språkpaket. Ägaren valde båda vägarna:

- **Standard oförändrad:** bara igenkänning i telefonen. Saknas appens språk där säger kokläget det
  och erbjuder engelska kommandon ("Röststyrning på svenska finns inte i telefonen. Använd engelska
  kommandon: next, back, repeat?" med **Använd engelska**). Valet sparas
  (`HandsfreeSettings.englishCommands`, nyckeln `handsfree_english_commands`) och syns som brytaren
  "Engelska kommandon" i arket när UI:t inte är engelskt; orden i "Säg så här" och "Hörde …" visas
  då på engelska. Igenkänningen sker fortfarande i telefonen.
- **Frivilligt undantag:** "Använd telefonens taltjänst" (`HandsfreeSettings.speechService`, nyckeln
  `handsfree_speech_service`, av som standard; i arket och i Mer → Kokläge och timers, kräver att
  rösten är på) lyssnar på appens språk med `SpeechRecognizer.createSpeechRecognizer` (telefonens
  vanliga taltjänst, till exempel Googles) och `EXTRA_PREFER_OFFLINE`. Texten säger rakt ut att talet
  kan skickas över internet till den tjänsten om inget nedladdat språkpaket finns. Utan taltjänst
  (`isRecognitionAvailable` falskt) står "Telefonen har ingen taltjänst".
- Planens regel "bara igenkänning i telefonen" har därmed detta frivilliga undantag. Kommandona tolkas
  lika på båda vägarna (`VoiceCommands`); varken ljud eller hörd text loggas eller sparas, bara det
  tolkade kommandot används. RECORD_AUDIO frågas fortfarande i sammanhanget. Där telefonen kan
  svenska i enheten ändras ingenting.

### Vad som ändrades

| Fel | Rättelse | Test |
|---|---|---|
| B1: "en" utan region gav fel 12 ("MDD does not support locale: en") | `VoiceLocales.resolve` (`:core:domain`): appens region, annars telefonens region om språket brukar ha den (`COMMON_REGIONS`), annars språkets vanliga (`DEFAULT_REGION`, svenska alltid `sv-SE`); igenkännarens listor (installerade, väntande, stödda) avgör när de finns. `VoiceCommandRecognizer.check(språk, motor)` svarar med `VoiceCheck(tillgång, fullständig tagg)`; ViewModeln skickar UI:ts språk som det är. Telefonens region läses ur `Resources.getSystem()` (appens eget språk har ingen). Uppläsningen får också region (`speechLanguage`) | `VoiceLocalesTest`, `HandsfreeViewModelTest.theRecognizerGetsTheUiLanguageAndListensWithARegion`, `VoicePlatformTest.withoutASpeechServiceTheCheckSaysSoInAFullTag` |
| B2: fel 13 ("inte nedladdat") och tomma listor gav "kan inte känna igen", och varje försök pep | `resultOfError`: 12 → `LANGUAGE_UNAVAILABLE`, 13 → `LANGUAGE_NOT_DOWNLOADED`; tomma listor → `VoiceAvailability.UNKNOWN` (första rundan avgör). Ett säkert fel avslutar lyssnandet direkt. 13 eller `DOWNLOADABLE` → `VoiceStatus.DOWNLOADABLE` med Hämta → `downloadLanguage` = `triggerModelDownload(intent, executor, ModelDownloadListener)` (API 34) → `DOWNLOADING`; klart → kontrollera och lyssna igen, schemalagt (eller inget svar på 5 min) → `DOWNLOAD_LATER` med "Försök igen", fel → Hämta igen med "Hämtningen gick inte" | `VoicePlatformTest` (felkoder, listor), `HandsfreeViewModelTest.notDownloadedOffersTheDownloadAndStopsListening`, `aMissingLanguageIsSaidAndCanBeDownloaded`, `aTapOnDownloadBeforeItIsOfferedDoesNotCount` |
| B3: svenska saknas i telefonens igenkännare | se beslutet ovan: `VoiceEngine.ON_DEVICE`/`SPEECH_SERVICE`, `VoiceStatus.OFFER_ENGLISH` och `NO_SPEECH_SERVICE`; igenkännaren byts när motorn byts | `HandsfreeViewModelTest.withoutTheLanguageOnTheDeviceTheEnglishCommandsAreOffered`, `noEnglishOfferWithoutEnglishOrInAnEnglishUi`, `theSpeechServiceListensInTheAppsLanguageWhenChosen`, `noSpeechServiceIsSaid`, `HandsfreeSettingsTest` (`:feature:shell`) |
| B11: uppläsningen var tyst vid medievolym 0 och volymknapparna byter steg | `StepSpeaker.observeSilent()` (volymen för strömmen uppläsningen spelar på, `AudioAttributes.volumeControlStream`, läst en gång i sekunden medan kokläget visas och uppläsning är vald eller har begärts) och `raiseVolume()` (`ADJUST_RAISE`, `FLAG_SHOW_UI`). `HandsfreeBar` visar raden "Medievolymen är avstängd, så uppläsningen hörs inte." med **Höj volymen**; arkets text om uppläsning nämner det | `HandsfreeViewModelTest.aSilentVolumeIsSaidAndCanBeRaised`, `VoicePlatformTest.aSilentMediaVolumeIsSeen` |

**Skärmbilder och ATF:** `HandsfreeDeviceTestScreenshotTest.kt` (`Rost*ScreenshotTest`, bilderna
`cook/*rost_*`: erbjudandet, engelska kommandon, Hämta/hämtar/senare/misslyckad, ingen taltjänst,
tyst volym, arket med valen; telefon ljust/mörkt/svenska/textstorlek 2, liggande på en rad,
surfplatta i båda lägena) och `RostAccessibilityTest`. Bilderna visar raden och arket för sig, inte
ovanpå kokläget. Omtagna: `cook/phone_fas5_handsfree_sheet_*` (arkets inledning och nya brytare),
`cook/phone_fas5_handsfree_unavailable_light_sv` (ny text) och `shell/handsfree_settings_*` (ny
brytare).

**Behöver enhet (ägaren):** engelska kommandon och nedladdningen på Samsung (Android System
Intelligence svarar med tomma listor), svenska med "Använd telefonens taltjänst" och ett nedladdat
svenskt paket, test 20 (9 av 10 med fläkten på) på den väg som fungerar, "Höj volymen" med
medievolymen på 0.
<!-- /Fas 5 rost -->

<!-- Fas 5 integration -->
## Integration av Fas 5 (0.7.0)

Banorna handla, kok och planera kom till main var för sig (se raderna ovan); integrationen
(`fas5/integration`) lade till det som behövdes för att de ska fungera tillsammans och satte versionen.

**Handsfree i inställningarna.** Kokläget slog bara på handsfree i sitt eget ark, och Mer → Kokläge
och timers sa ingenting om det. Sidan har nu gruppen Handsfree (`CookingSettingsScreen`
`HandsfreeGroup`): huvudbrytaren, röstkommandon och läs upp varje steg, samma `HandsfreeSettings`
som arket (`SettingsAction.SetHandsfree` → `SettingsRepository.setHandsfree`, `CookingUiState.handsfree`).
Röst och uppläsning går bara att ändra när huvudbrytaren är på, som i arket. Slås rösten på frågar
routen efter `RECORD_AUDIO` (i sammanhanget, plan §8.1); säger användaren nej visar kokläget "Tillåt"
som förut. Strängarna ligger i `feature/shell` `strings_handsfree.xml` (engelska och svenska).
Tester: `SettingsViewModelTest.handsfreeIsTheSameSettingAsCookModesSheet`, `HandsfreeSettingsTest`
(Compose), ATF och nya referensbilder `shell/handsfree_settings_{phone,tablet}_{light,dark_sv,off_font_scale_2_light}`;
`settings_*cooking*` är omtagna eftersom sidan fick en grupp (Screenshots 43472197684). Bruset i
pantry- och books-bilderna från samma inspelning checkades inte in.

**Röktest (`Phase5IntegrationSmokeTest`).** (a) Demoläget, inte en enda begäran: handsfree slås på
under Mer → Cook mode and timers; köksskärmen → "Cook" öppnar kokläget med "Volume keys turn the
steps", och riktiga volymknappar byter steg 1 → 2 → 1; en timer i laxens första steg (20 min), "Cook
another recipe" med Friday tacos och en timer i dess första steg (5 min); tillbaka på köksskärmen
står båda timrarna med sitt recept ("<recept>: … left"). Med ett enda recept säger timerkortet bara
steget ("Potatoes · 20 minutes, … left"); receptets namn kommer när det finns två. (b) Inloggad mot
`FakeTandoor`: två "mjölk" i liter och två "grädde" i dl; listan visas som rutnät, butiksläget öppnas
från listans meny och har raden "3 l mjölk, …, 2 rows on the list"; avbockningen når servern som
**en** `POST …/bulk/` för båda posterna och ingen `PATCH`; tillbaka står listan kvar som rutnät och
grädden är orörd.

**Kontrollerat utan ändring:** köksskärmen läser `TimerController.timers`, så timrar från båda
recepten i ett kokläge syns där med receptets namn (scenario a). Butiksläget och rutnätet använder
`GroupedShopping.rows` från banan handla. Synk och lagring har påminnelserna (banan planera) och
Kokläge och timers har nu handsfree; gäster och demoläget ser handsfree (bara lokala val) men inte
påminnelserna. Inga nya notiskanaler (kvällspåminnelsen använder `meal_reminders` från 0.6.0), ingen
ändring av Room (schema 6) och ingen ny navigering.

**Version:** versionCode 9, versionName 0.7.0. `CHANGELOG.md` `[0.7.0] – 2026-11-13` med banornas
punkter, handsfree i inställningarna och "Kvar till senare"; `[Unreleased]` är tom.

**Kvar (behöver enhet):** köksprovet med fläkten på (9 av 10) och tre timmar på en riktig surfplatta
(banan kok); sommartidsnätterna på en riktig telefon (banan planera). Två recept sida vid sida på en
bred skärm är inte byggt (banan kok). Formens storlek följer med till inköpslistan sedan
komplettering 1 (se "Fas 5 – läge").
<!-- /Fas 5 integration -->

<!-- Fas 5 handla -->
## Sammanslagning och rutnät (`:feature:shopping`, `:core:domain`, `:core:sync`, Fas 5, handla)

Plan §8.2 "Sammanslagning i vyn" och "Rutnätsvy med stora rutor"; fakta i
`api-schema/fixtures/<version>/FACTS.md` "Fas 5 – omräkning och sammanslagning"
(`Phase5ConversionContractTest`, eget steg i `contract.yml` efter webbens utcheckning, inspelningar i
`fas5/handla/`, bevakningen jämför `fas5.handla`). **Bara vyn slår ihop:** posterna på servern står
kvar var för sig; ingen schemaändring (Room är kvar på 6).

**Omräkningen (`:core:domain` `UnitConverter`, ren).** Tandoors egna data: spacets omräkningar
(`/api/unit-conversion/`, livsmedelsspecifika före allmänna, i båda riktningarna) och Tandoors bastabell
(`CONVERSION_TABLE` i `unit_conversion_helper.py`, samma i 2.6.13–2.7.2: vikt `g`, `kg`, `ounce`,
`pound`, volym `ml`, `l`, `tbsp`, `tsp`, `us_cup` …) med enhetens `base_unit`, eller namnet när den
saknas. Ingen egen översättningstabell (plan §6.7): `dl` finns inte i Tandoors tabell, så "1 dl = 100
ml" måste finnas som omräkning i spacet (Fas 1:s kontraktsspace har den). Varje omräkning är en faktor,
så omräknaren söker en väg mellan enheterna (bredden först: livsmedelsspecifik, allmän, bassteg) och
hittar också det Tandoors enkelriktade ordning missar (1 l → 1000 ml → 10 dl; ett mål utan
`base_unit` via namnet). Där Tandoor räknar ut en omräkning för ett recept blir resultatet detsamma.
En enhet utan id (en post skapad offline) hittas på namnet. Svaren cachas i omräknaren (trådsäker).

**Sammanslagningen (`:core:domain` `ShoppingMerge`, `MergedShoppingRow`, `ShoppingQuantity`).** En rad
per livsmedel (namnet, som Tandoor håller unikt per space; en offlinepost har inget livsmedels-id än)
och läge (avbockad eller inte), inom varje avsnitt (`ShoppingGrouping`: avdelningarna, "Köp senare",
"Avbockat"). Mängderna räknas om till den enhet flest poster har (lika: första postens) och läggs
ihop; det som inte går att räkna om står kvar på samma rad efter nästa vanligaste enhet ("5 dl + 1
st"), som webben, som visar en rad per livsmedel med en mängd per enhet och aldrig räknar om. Poster
utan mängd ("mjölk") hör till raden men lägger inte till något. Summorna hålls till 6 decimaler;
skärmen avrundar som webben (`ShoppingLineFormat`, användarens decimaler, decimalkomma på svenska).
Tandoors poster har ingen anteckning (FACTS), så det som skiljer dem är receptet: raden visar alla
recept den kommer från. `ShoppingSection.rows`, `GroupedShopping.laterRows`/`checkedRows`/`rowOf(id)`;
`entries` finns kvar för det som gäller posterna (bocka av alla i en avdelning, rensa, ändra).

**Vad en rad gör (`ShoppingViewModel`, `StoreModeViewModel`).** Radens id är dess första posts id, och
varje id i raden hittar raden (`rowOf`). Bocka av / avmarkera och "Ångra": `setChecked(alla id)`, som
köar en BULK_CHECK-rad per post med samma `batch_key` och skickas som **ett** `POST .../bulk/` (av och
på igen före sändning tar ut varandra, inget skickas; `MergedRowSyncTest`). "Köp senare" och "Köp nu"
gäller hela raden; "Ångra" ger varje post tillbaka sin egen tid. Lång tryckning öppnar Ändra för första
posten med radens poster som chips ("Rader på listan", `EditEntryState.parts`, `ShoppingAction.EditPart`);
"Spara" ändrar bara den valda posten. Räknare (avdelningens antal, "Köp senare (n)", "Avbockat (n)",
framstegsraden, "Rensa"-frågan, butiksläget) räknar rader som skärmen visar. Delningstexten använder
raderna.

**Cachen (`:core:sync` `SyncStateUnitConversionRepository`, `:core:data` `UnitConversionRepository`).**
En `sync_state`-rad per konto (`unit_conversions`, JSON i `hash`: reglerna och enheterna de nämner),
skriven av `ShoppingTables` med de andra små tabellerna (start högst en gång i timmen, var 6:e timme)
när listan är komplett; följer kontot (`deleteAccountData`). **Aldrig för gäster:** Tandoor svarar en
gäst 403 med `detail`, som `ErrorClassifier` tar för en avvisad token (`isGuest` före anropet). Läsaren
slår ihop spacets enheter (`unit`, med `base_unit`) och cachens. Demoläget läser demodatabasen: dess
enheter, inga omräkningar (samma enhet och bastabellen på namnet slås ändå ihop). En trasig rad läses
som inga omräkningar. `ShoppingSource` bygger en ny `UnitConverter` när cachen ändras. Testservrarna
(`TestServer`, röktestets `FakeTandoor`) svarar på `/api/unit-conversion/` med `fas1/unit-conversion-list`.

**Rutnätet (`ShoppingTiles`, `ShoppingViewPreferences`).** "Visa som rutnät"/"Visa som lista" i listans
meny (`ShoppingAction.ToggleGrid`, även för gäster, det ändrar bara vyn). Valet sparas per konto i en
egen liten Preferences DataStore (`:core:datastore` `ShoppingViewStore`, filen
`shopping_view.preferences_pb`, bara konto-id:n; demoläget har en egen nyckel; konton som lämnat
telefonen rensas vid nästa ändring), av som standard (`:core:sync` `DefaultShoppingViewPreferences`).
Rutorna står i samma kort som raderna (avdelningarna i butikens ordning, två kolumner från 640 dp,
"Köp senare", "Avbockat"), minst 112 dp breda och 104 dp höga, så många per rad som får plats (minst
två). En ruta visar livsmedlet, mängden och avdelningen; tryck bockar av, lång tryckning öppnar Ändra;
**en** TalkBack-nod ("5 dl + 1 st grädde, Mejeri, Potatisgratäng, Kladdkaka, 3 rader på listan",
läget, "Bocka av", "Köp senare"/"Ändra" som åtgärder). Avbockade rutor har bock och genomstrykning,
"köp senare" en klocka; färgen är aldrig enda tecknet. Gästens rutor gör ingenting.

**Tester:** `ShoppingMergeTest` (`:core:domain`: samma enhet, densitet för ett livsmedel, bara för sitt
livsmedel, vikt och volym ur bastabellen, eget steg efter bassteg, ingen omräkning, vanligaste enheten,
avrundning, avbockat och inte, olika recept, utan mängd, utan enhet, offlineposter, faktorer åt båda
hållen), `MergedRowSyncTest` (`:core:sync`: en BULK_CHECK per post och ett bulkanrop, av och på igen
skickar inget, cachen per konto och källa, gästen frågar aldrig, trasig cache),
`PreferencesShoppingViewStoreTest`, `MergedGroupingTest`, `MergedRowsViewModelTest` (en rad, utan
omräkningar bara samma enhet, bocka av/avmarkera/ångra alla, köp senare med egna tider tillbaka,
ändra en post i taget, rutnätet per konto och för gäster, butiksläget), `MergedRowsScreenTest` (en
nod per rad och ruta med beskrivning, läge, roll och åtgärder, gästen, menyn, chipsen i Ändra), ATF
(`ShoppingAccessibilityTest`, de nya `LIST_MERGED`, `GRID*`, `EDIT_MERGED`, `STORE_MODE_MERGED`) och
referensbilder (`ShoppingScreenshotTest`: `phone_shopping_merged_*`, `phone_shopping_grid_*`,
`phone_landscape_shopping_grid_light`, `tablet_portrait_shopping_grid_*`, `tablet_shopping_grid_*`,
`phone_shopping_edit_merged_light_sv`, `phone_store_mode_merged_light_sv`).
<!-- /Fas 5 handla -->

<!-- Fas 5 planera -->
## Påminnelser kvällen innan och på morgonen (`:core:sync`, `:core:domain`, `:feature:mealplan`, `:feature:shell`, Fas 5, planera)

Plan §8.3 "Påminnelse kvällen innan" ("Tina ut kycklingen"), §8.7 kanalen "Måltidspåminnelser"
(finns sedan 0.6.0, byts aldrig) och Fas 4:s öppna punkter om morgonnotisen. Ingen ny endpoint,
inget nytt Room-schema (kvar på 6): anteckningen är Tandoors `note`, det som redan sagts ligger i
`sync_state`, inställningarna i DataStore.

**Syntaxen (`:core:domain` `MealReminderNote`).** En rad i måltidens anteckning som börjar med
`Påminn:` (svenska, appen skriver så på svenska) eller `Remind:` (engelska), valfritt skiftläge,
mellanslag och ett Markdown-listtecken (`- `, `* `) före; texten efter kolon är notisens text. En
rad utan text räknas inte, vid flera gäller den första med text. Raden läses lika naturligt på
webben. `withReminder` sätter, byter (raden behåller sin plats och sitt ord) eller tar bort raden;
`withoutReminder` ger resten. `MealReminders.due(meals, dag)`: måltiderna som **börjar** den dagen
(en måltid över flera dagar påminns en gång), i måltidstypens ordning, en per nyckel
(`dag|namn|text`, inte id: en offlinemåltid byter id när den skickas). `MealReminderNoteTest`.

**Planera måltid (`PlanMealViewModel`, `PlanMealScreen`).** Fältet "Påminn kvällen innan" (ikon
larm, exempel "t.ex. Tina ut kycklingen", förklaring om inställningen) under anteckningen. Vid
öppning delas anteckningen i anteckningsfältet och påminnelsefältet; `fullNote` sätter ihop dem:
oförändrat ger exakt den gamla anteckningen (ingen PATCH), en ny text behåller ordet från webben
("Remind:"), annars språkets ord (`mealplan_reminder_keyword`, "Påminn"/"Remind", får bara vara ett
av dem), tomt fält tar bort raden, en rad som skrivits för hand i anteckningen står kvar.
`PlanMealAction.Reminder(text, keyword)`.

**Schemaläggaren (`:core:domain` `WallClockSchedule`, `:core:sync` `reminder/DailyReminderWork.kt`).**
Varje körning planeras som ett lokalt **datum och klockslag** (`DailyRun`), aldrig som "24 timmar
efter förra": ögonblicket räknas ut i den tidszon telefonen har när det behövs (`occurrence`; en tid i
vårens glapp blir första ögonblicket efter, en dubbel tid på hösten den första). Det rättar Fas 4:s
fel: morgonkollen var periodiskt arbete på 24 timmar som flyttade nästa körning med
`setNextScheduleTimeOverride`, och när den inte tog (en körning som aldrig kom så långt, en
åsidosättning som WorkManager tappade) tog perioden över, så efter sommartid kom notisen 07 eller 09
tills den slogs av och på. Nu:

| Del | Innehåll |
|---|---|
| `DailyReminderKind` | `PANTRY_EXPIRY` (`tandem.reminder.pantry_expiry`, batteri inte lågt) och `MEAL` (`tandem.reminder.meal`, inga villkor); inget nätkrav |
| `WorkManagerDailyReminderScheduler` | **engångsarbete** per körning med fördröjningen till `DailyRun` i telefonens zon och indata `date`, `minutes`, `retry`, `at` (det planerade ögonblicket). `ensure(kind, tid)` (varje appstart och varje ändrad tid): behåller en plan för samma tid och samma ögonblick i dagens zon, en körning som pågår, eller dagens försenade; annars `REPLACE` med nästa. `planAfterThisRun` (från en körning): `APPEND_OR_REPLACE`, så den pågående inte stoppas och nästa väntar på den. `cancel` tar bort planen och Fas 4:s periodiska `tandem.pantry.expiry` |
| `DailyReminderWorker` | en körning som startar tidigt i telefonens zon (tidszonen bytt under väntan) planerar om sig själv och gör inget; annars jobbet, sedan nästa: ett nytt försök samma dag om jobbet ber om det, annars nästa dag med tiden som gäller **nu** (`next(.., after = datum)`). Alltid `success`. Utan indata (startad för hand, röktestets `SmokeWorkerReceiver`) körs jobbet direkt för i dag och inget planeras. En körning av Fas 4:s periodiska arbete (taggen `tandem.pantry`) gör bara `ensure` |
| `DailyReminderJob` | `time()` (vald tid när inställningen är på och ett riktigt konto är aktivt, annars null: inget planeras efter körningen) och `run(DailyRun?)` |

`PantryExpiryWorker` (samma klassnamn som i Fas 4, så röktestet och WorkManagers sparade namn
fungerar) och `MealReminderWorker` är tunna skal; consumer-rules behåller namnen. Överlever omstart
(WorkManager), fungerar offline.

**Morgonnotisen.** `AppSettings.pantryExpiryTime` (DataStore `pantry_expiry_time_minutes`, 08.00).
`PantryExpiryReminders` följer inställning, tid och konto med `ensure`/`cancel`. Nattspärren
(`ExpiryReminder.isQuiet`) slutar vid den valda tiden när den är före 07 och börjar vid midnatt när
den är efter 21; `retryRun` ger nytt försök två timmar senare samma dag (Tandem på skärmen).

**Kvällspåminnelsen.** `AppSettings.mealReminders` (av) och `mealReminderTime` (19.00; DataStore
`meal_reminders`, `meal_reminder_time_minutes`).

| Del | Fil | Innehåll |
|---|---|---|
| Kollen | `core/sync/mealplan/MealReminderCheck.kt` | i ordning: inställningen, konto (demo och utloggad aldrig), gäst, kvällens datum (en körning som skjutits förbi midnatt gör inget), före den valda tiden (bara bevakaren), behörighet/kanal. Med nät läses planen först (`MealPlanRepository.refresh`), annars den lokala. Morgondagens måltider (`observeWeek`), `MealReminders.due`; `sync_state` `meal_reminders_notified` (`window_from` = måltidernas dag, `hash` = JSON-nycklar): nya postas, de som inte längre gäller (flyttad, borttagen, raden borta, ny text) tas bort och glöms. `withdrawAll` när inställningen slås av |
| Notisen | `core/sync/platform/MealReminderNotifier.kt` | kanalen `meal_reminders`, taggen `TandemNotificationIds.MEAL_REMINDER_TAG`, id från nyckeln (en per måltid), rubrik = påminnelsens text ("Tina ut kycklingen"), text "Middag i morgon: Kycklinggryta" (måltidstypen som Tandoor kallar den), ikon `ic_stat_tandem_pantry`, kategori påminnelse. Tryck: `AppOpenDestinations.WEEK_DAY_PREFIX` + datum → `ShellOpenRequest.WeekDay` → Veckan, `WeekAgendaKey(weekStart = dagen)`: en dag som inte är måndag öppnar sin vecka med dagen vald (först i agendan, öppen bredvid dagarna på breda fönster). `AndroidAccountNotifications` tar bort dem vid kontobyte |
| Planen och bevakaren | `core/sync/mealplan/MealReminderSchedule.kt` | startas av `SyncStarter`; `ensure`/`cancel` som morgonnotisen. Medan processen lever (den gör det när synken kör, också i bakgrunden) bevakas kvällen från den valda tiden till midnatt: varje ändring av morgondagens påminnelser (här, på webben via synken, flyttad eller borttagen måltid) kör kollen igen efter 2 s, utan nätläsning |
| Inställningarna | `feature/shell/settings/ReminderSettings.kt` | "Påminnelse kvällen innan" under "Notis när något går ut" på Synk och lagring (dold för gäst och i demoläget), med förklaringen av raden; påslagen utan behörighet → systemdialogen (`setNotification`), nekad → raden om Behörigheter. Raden "Tid" (en TalkBack-nod, knapp "Ändra tid") under varje påslagen påminnelse öppnar Materials tidsväljare i en dialog (urtavla, eller två fält vid teckenstorlek över 1,3 eller låga fönster; 24 timmar som telefonen) |

**Röktest (`Phase5PlaneraSmokeTest`).** En måltid i morgon med anteckningen "Dubbel sats.\nPåminn:
Tina ut kycklingen" i `FakeMealPlan` (`web(note = …)`); med inställningen av postar kvällsarbetet
inget, påslagen (Synk och lagring) postar det **en** notis i kanalen `meal_reminders` med rubriken
"Tina ut kycklingen" och receptets namn i texten, och en andra körning ändrar inget. Arbetet körs med
`am broadcast -n <paket>/casa.moller.tandem.smoke.SmokeWorkerReceiver --es worker meal` (utan indata:
för i kväll, oavsett klockslag), med processen borta som en riktig kväll. Trycket på notisen
(Veckan på dagen) är testat i `ShellNavigationStateTest` och `OpenLaunchTest`, inte i röktestet.

**Det instabila core:sync-testet ("Database is closed", `UncaughtExceptionsBeforeTest`).** Det som
körde i bakgrunden i ett test (det ivriga statusflödet i `DefaultSyncRepository`, spegeln,
bevakarna) körde på `Dispatchers.Default` och kunde leva kvar efter att testet stängt databasen; ett
undantag där hamnade hos kotlinx-coroutines-tests globala hanterare och fällde **nästa** test.
`SyncTestGraph` har nu en egen dispatcher (fyra trådar) för `scope` och en egen
`CoroutineExceptionHandler` (`backgroundFailures`); `closePhone` avbryter och väntar in scopet,
stänger dispatchern och väntar på dess trådar **innan** databaserna stängs, och fäller testet självt
om något inte stannat inom 10 s (förut tyst). `DefaultSyncRepository` tar redan sitt scope injicerat
(`@ApplicationScope`). Bevis: `:core:sync:testDebugUnitTest` grönt i sex körningar i rad av `pr.yml` på
banan (43437910440, 43441517435, 43445514988 och 43453333263 försök 1–3), utan
`UncaughtExceptionsBeforeTest`.

**Tester:** `WallClockScheduleTest` (nästa körning, mars och oktober, glapp och dubbeltid, tidig i ny
zon, efter midnatt, nattspärren med vald tid, `retryRun`), `MealReminderNoteTest`,
`DailyReminderWorkTest` (testets WorkManager: planen behålls, ny tid och ny zon ersätter, avbryt,
nästa efter den pågående, mars, tidig start, ingen plan när av, för hand, Fas 4:s arbete),
`PantryExpiryWorkTest` (begäran, arbetaren med den riktiga kollen, oktober 08.00 → 08.00 efter 25 h,
nytt försök, planen följer inställning, tid och konto, Fas 4:s periodiska arbete ersätts),
`MealReminderCheckTest` (en per måltid och kväll, flyttad/borttagen/ändrad, offlinemåltid som skickas,
före tiden och efter midnatt, tidszon, av/utloggad/demo/gäst/behörighet, `withdrawAll`),
`MealReminderScheduleTest`, `PreferencesSettingsStoreTest`, `SettingsViewModelTest`,
`PlanMealViewModelTest`, `WeekViewModelTest`, `ShellNavigationStateTest`, `OpenLaunchTest`,
`ReminderSettingsTest` och `PlanMealReminderTest` (UI, skott och ATF: `shell/reminders_*` på telefon,
liggande telefon, surfplatta i båda orienteringarna, mörkt, svenska, teckenstorlek 2, blockerad;
`mealplan/*plan_meal_reminder*`).
<!-- /Fas 5 planera -->

<!-- Fas 5 kalender -->
## Matsedeln i kalendern (`:core:sync`, `:core:domain`, `:core:network`, `:feature:mealplan`, `:feature:shell`, Fas 5, kalender)

Plan §3.1 (Wear och iCal får egna, smalare tokens), §7 #36, §10 Fas 5 ("prenumerationen visar veckans
måltider i telefonens kalender och uppdateras inom 24 h"). Fakta i `api-schema/fixtures/<version>/FACTS.md`
"Fas 5: matsedeln i kalendern" (`Phase5IcalContractTest`, eget steg i `contract.yml`, inspelningar i
`fas5/kalender/`, bevakningen jämför `fas5.kalender`). Två oberoende val, **båda av som standard**, på en
sida som nås från Veckans meny ("⋮" → "Matsedeln i kalendern") och från Mer → Inställningar. Ingen
ändring av Room (schema 6): länken ligger i `sync_state`, valet i en egen liten DataStore.

**Varför två val.** Många kalenderappar på Android kan inte prenumerera på en adress (Samsung Kalender
kan bara via ett konto), så appen skriver också själv matsedeln i en lokal kalender (b). Länken (a) är
för den som vill ha matsedeln i en kalender som prenumererar (Google Kalender på webben, andra enheter).

**b) Visa i telefonens kalender.**

| Del | Fil | Innehåll |
|---|---|---|
| Händelserna | `core/domain/mealplan/MealCalendarEvents.kt` | en händelse per måltid i synkens fönster (i dag −14 .. +42 dagar), titel `<måltidstyp>: <titel eller recept>` som Tandoors eget flöde, beskrivning = anteckningen; med måltidstypens tid: start då i **telefonens** zon och slut en timme efter tiden på sista dagen (Tandoors flöde ger också 60 minuter), annars heldag (UTC-midnatt, `EVENT_TIMEZONE` UTC, som leverantören kräver). En tid i vårens glapp blir första ögonblicket efter. Nyckeln `<konto-id>/<måltids-id>` (`SYNC_DATA1`) och ett FNV-1a-fingeravtryck av allt som syns (`SYNC_DATA2`). `changes(önskade, lagrade)`: nya läggs till, ändrade skrivs om på sin rad, dubbletter, okända rader och måltider som inte längre finns tas bort; en andra körning gör ingenting |
| Leverantören | `core/sync/calendar/CalendarGateway.kt` | `AndroidCalendarGateway` på `CalendarContract` som synkadapter för ett **lokalt** konto (`ACCOUNT_TYPE_LOCAL`, namnet "Tandem"): kalendern `tandem_meal_plan` ("Tandem – matsedel", `meal_calendar_name` i core:sync), skrivskyddad i kalenderappar (`CAL_ACCESS_READ`), händelserna "ledig". Inget konto läggs till i telefonens inställningar, inget skickas någonstans. Skrivningar i satser om 100 (`applyBatch`); att ta bort kalendern tar dess händelser |
| Skrivaren | `core/sync/calendar/PhoneMealCalendar.kt` | läser den lagrade matsedeln (`MealPlanRepository.observeWeek` för veckorna i fönstret, offline) och för kalendern i takt, seriellt (mutex). Bara när valet är på och ett riktigt konto är aktivt (**gäster får**: det läser bara det lagrade); saknad behörighet eller en leverantör som vägrar sparas som problem (`LocalMealCalendarProblem`) i stället för att kastas. **Av** (`turnOff`: avstängd, utloggad, demoläge, kontot lämnar telefonen) sparar "av" och tar bort kalendern i **samma** steg under låset, så en skrivning som väntar (arbetet, följet, "Uppdatera nu") aldrig lägger tillbaka den (komplettering-enhet) |
| Valet | `core/datastore/MealCalendarStore.kt` | egen fil `meal_calendar.preferences_pb`: på/av, senaste skrivning, antal måltider, problemet. Inget personligt |
| Följet | `core/sync/calendar/MealCalendarSchedule.kt` | startas av `SyncStarter` (en rad). Med riktigt konto och b eller a på finns det periodiska arbetet, annars avbryts det. Medan processen lever skrivs kalendern om 2 s efter varje ändring av matsedeln i fönstret (här, eller från webben via synken, flyttad eller borttagen måltid) och vid byte av konto (det andra kontots matsedel ersätter). **Utloggad eller demoläge:** kalendern tas bort och valet slås av |
| Arbetet | `core/sync/work/MealCalendarWork.kt` | `MealCalendarWorker` (periodiskt **var 12:e timme**, unikt `tandem.meal_calendar`, KEEP): med nät läses matsedeln (`MealPlanRepository.refresh`, genom `RemoteCaller`) och länkens token förnyas vid behov; sedan skrivs kalendern. Så är kalendern aldrig mer än ett dygn efter, också om synkintervallet är "manuellt". Klassnamnet behålls av `consumer-rules.pro` |

Behörigheterna `READ_CALENDAR`/`WRITE_CALENDAR` (core:sync:s manifest) frågas **i sammanhanget** när
brytaren slås på (`ActivityResultContracts.RequestMultiplePermissions`); nej lämnar valet av och visar ett
kort med "Tillåt" och "Öppna inställningar". Återkallas behörigheten senare visar sidan "Tandem kan inte
längre uppdatera kalendern". Avinstalleras appen ligger den lokala kalendern kvar i telefonen (Android
tar inte bort lokala konton): stäng av valet först (står i "Kvar").

**a) Prenumerationslänk.**

| Del | Fil | Innehåll |
|---|---|---|
| Adressen | `core/network/capabilities/MealPlanIcal.kt` | `<server>/api/meal-plan/ical/?access_token=<token>` (inga datum: flödet räknar −90..+360 dagar när det läses); `webcalUrl` för kalenderappar. `tokenInUrl(version)`: alla versioner appen godtar (sett i 2.6.13 och 2.7.1); bevakningen larmar om det ändras, då döljs valet (`MealCalendarLinkBlock.UNSUPPORTED`) |
| Tokenen | `core/sync/calendar/MealCalendarLinks.kt` | en **egen** token med scope `mealplan` (`POST /api/access-token/`, ett år), aldrig kontots. Sparas per konto i `sync_state` `meal_calendar_link` (JSON: id, token, utgång, tokens kvar att återkalla), följer kontot (`deleteAccountData`), databasen säkerhetskopieras aldrig. "Ny länk": ny token först, sedan återkallas den gamla (misslyckas det sparas id:t och återkallas vid nästa arbete). "Stäng av": `DELETE`; offline behålls länken (den vore annars giltig på servern), 404 räknas som återkallad. Förnyas **på plats** (`PATCH expires`, samma token, adressen fungerar vidare) när under 60 dagar återstår. Alla anrop genom `RemoteCaller` (kretsbrytaren, takten). Inte för gäster (`MealCalendarLinkBlock.GUEST`) eller i demoläget |

`AuthService.renewAccessToken` (`PATCH api/access-token/{id}/`) och `GET /api/meal-plan/ical/` (anropas av
kalenderappen, inte av Tandem) står i `api-schema/used-endpoints.txt`.

**Sidan (`feature/mealplan/calendar/`).** `MealCalendarScreen(state, onAction, onBack)` +
`MealCalendarViewModel` + `MealCalendarRoute`, nyckeln `MealCalendarKey` (`navigation/MealPlanKeys.kt`).
En kolumn med läsbredd (bredvid Mer på breda fönster, `ListDetailSceneStrategy.detailPane`): inledning,
gruppen "Telefonens kalender" (brytaren är **en** TalkBack-nod med rollen brytare, "Uppdaterad … · n
måltider" som levande region, "Uppdatera nu"), korten för behörighet och leverantör, gruppen
"Prenumerationslänk" ("Skapa länk"; sedan adressen markerbar med utgången, "Kopiera" (urklippet märkt
känsligt, Android visar själv bekräftelsen), "Dela", "Öppna i kalenderapp" bara när en app öppnar
`webcal://` (`<queries>` i feature:mealplan:s manifest), annars en förklaring, "Ny länk" och "Stäng av"
med fråga först) och varningen "Alla som har länken kan läsa er matsedel". Demoläget och inget konto: en
förklaring. Gäst och för gammal server: förklaring i stället för länken. Veckan: `WeekAction.OpenCalendar`
i den nya menyn (`WEEK_MENU_TAG`), `WeekRoute(onOpenCalendar)`. Skalet: `ShellFeatures.Week(onOpenCalendar)`
och `ShellFeatures.MealCalendar(onBack)`, raden i Mer → Inställningar efter AI, `MealCalendarKey` i
`isMorePage`. Strängarna i `feature/mealplan` `strings_calendar.xml` (engelska och svenska).

**Röktest (`Phase5KalenderSmokeTest`).** En middag i morgon från webben; behörigheterna ges med `pm grant`
(som efter "Tillåt"); Mer → "Meal plan in your calendar" → brytaren: emulatorns riktiga
kalenderleverantör har **en** händelse "Middag: Krämig svamppasta" kl. 18 i morgon i Tandems lokala
konto; "Update now" lägger inte till något; av tar bort händelserna. Testets APK läser leverantören med
`READ_CALENDAR` (egen behörighet i smoke-manifestet).

**Tester:** `MealCalendarEventsTest` (tid i telefonens zon, heldag, flera dagar, mars och oktober i
Europe/Stockholm och glappet, annan zon, titlar, fönstret, idempotens, flyttad/borttagen/dubblett/okänd,
annat konto), `PhoneMealCalendarTest` (Robolectric mot `FakeCalendarProvider`: en SQLite-leverantör med
de riktiga kolumnerna och leverantörens regler för synkadapter, obligatoriska fält, borttagning och
kaskad; egen kalender, tider, en andra skrivning gör inget, flyttad/borttagen/främmande, fönstret,
av/demo, återkallad behörighet), `MealCalendarLinksTest` (scope `mealplan`, adressen utan kontots
token, ny länk återkallar efter, stäng av offline behåller, 404, förnyelse på plats, gäst och demo),
`MealCalendarScheduleTest` (följer planen, utloggad och demo tar bort och slår av, arbetet läser med
nät, periodiskt 12 h), `PreferencesMealCalendarStoreTest`, `DatastoreFilesTest`,
`MealCalendarViewModelTest` (behörigheten i sammanhanget, nej, på/av/uppdatera, ny länk och stäng av
väntar på ja, felmeddelanden), `MealCalendarScreenTest` (en nod för brytaren, knapparna, utan
kalenderapp, frågan, gäst, gammal server, demo; ATF och referensbilder `mealplan/*meal_calendar*` på
telefon stående och liggande, surfplatta i båda orienteringarna, mörkt, svenska, teckenstorlek 2).

**Kvar:** behöver enhet (ägaren): b) i Samsung Kalender/Google Kalender och uppdaterad inom ett dygn;
a) prenumeration i en kalender som stöder det. Den lokala kalendern finns kvar efter avinstallation.
Sedan integrationen av 0.8.0 återkallas länkens token när kontot loggas ut eller tas bort (med nät;
se "Integration av Fas 5 (0.8.0)"); offline gäller den på servern tills den går ut eller tas bort i
Tandoor.
<!-- /Fas 5 kalender -->

<!-- Fas 5 butik -->
## Påminnelse nära butiken (`:core:sync`, `:core:domain`, `:core:datastore`, `:feature:shopping`, `:feature:shell`, Fas 5, butik)

Plan §7 #34 (geofence per butik, opt-in, lokalt), §8.2 (butiker och butiksläget), §8.7 (kanalerna:
påminnelsen går i **"Inköpslistan"** (`shopping`), som finns sedan Fas 4; ingen ny kanal), §10 Fas 5
("inom 200 m från vald butik och högst en gång per besök, batteripåverkan under 1 % per dag"). Ingen
ny endpoint, ingen ändring av Room (schema 6): platserna och besöken ligger i en egen liten DataStore.
"Klart när" står i "Fas 5 – läge".

**Beroende.** `com.google.android.gms:play-services-location` 21.4.0 (Google Maven, 2026-06-25, sha1
kontrollerad) i `core:sync`, bara för geofences och en position. Den drar in play-services-base/-basement
18.9.0 och -tasks 18.4.0 (inga telemetribibliotek). Utan Play-tjänster (eller med för gamla) säger
`GooglePlayServicesCheck` nej och sidan visar "Kräver Google Play-tjänster" i stället för valet.

**Den rena logiken (`:core:domain` `storereminder/`).**

| Del | Innehåll |
|---|---|
| `GeoText.parse` | en plats ur inklistrad text, utan tjänst eller karta: `geo:` (RFC 5870 och Androids `geo:0,0?q=lat,lon(namn)`; `geo:0,0` ensam är ingen plats), kartlänkar (`!3d…!4d…` före `@lat,lon`, `q=`/`query=`/`ll=`/`center=`/`destination=`/`daddr=`, `mlat`/`mlon`, `#map=z/lat/lon`), två tal **med decimaler** (punkt med valfri avgränsare, komma bara med mellanslag eller semikolon emellan), väderstreck (`N`/`S`/`E`/`W`/`Ö`/`V`, grader) och grader-minuter-sekunder. Utanför intervallet eller tvetydigt ("59, 18") ger null. `GeoPoint.toString` skriver aldrig ut platsen |
| `StoreVisits` | regeln "en gång per besök": ENTER påminner om butikens förra besök är slut (EXIT, eller äldre än `STALE_VISIT` = 12 h, så en EXIT som tappades efter en omstart inte tystar butiken för gott) och förra påminnelsen var minst `MIN_GAP` = **3 h** sedan; ENTER utan EXIT emellan är samma besök. Händelser upp till 10 min i fel ordning (två körningar som korsas) ignoreras, ett större steg bakåt är en ändrad klocka. Bara en **postad** påminnelse räknas mot mellanrummet (tom lista tystar inte nästa besök) |
| `StoreReminderRadius` | 100–500 m i steg om 50 (reglaget har 7 steg mellan ändarna), 200 m från början |
| `StoreFences` | geofencerna som ska finnas: påslagna butiker med plats när valet är på, högst 100 (Play-tjänsternas gräns), id `tandem.store.<butiks-id>` (inget annat), FNV-1a-fingeravtryck av uppsättningen |
| `StoreReminderCount.open` | det som är kvar att köpa: inte avbockat och inte "köp senare", samma räkning som snabbinställningens "7 kvar" |

**Lagringen (`:core:datastore` `StoreReminderStore`).** Egen fil `store_reminders.preferences_pb`
(`DatastoreFiles.STORE_REMINDERS`, utanför säkerhetskopian som allt annat): per konto (`account.<id>`)
JSON med på/av, butikernas platser (`StoreSpotRecord`, `toString` utan plats), besöken och senaste
problemet, plus en enhetsgemensam `registration` (konto, fingeravtryck, telefonens `BOOT_COUNT`,
appens versionCode). `retainOnly` glömmer konton som lämnat telefonen.

**Plattformen (`:core:sync` `storereminder/`, allt bakom små gränssnitt så logiken testas utan Play-tjänster).**

| Del | Fil | Innehåll |
|---|---|---|
| Geofencerna | `PlayStoreReminderPlatform.kt` `PlayGeofenceGateway` | `GeofencingClient`: alla appens geofences byts mot de önskade (ENTER och EXIT, `NEVER_EXPIRE`, svarstid **120 s** (`RESPONSIVENESS_MILLIS`, låter Play-tjänsterna samla positioner i stället för att väcka GPS:en), **ingen** utlösning när de läggs in, så att slå på i butiken inte påminner direkt). En gemensam muterbar PendingIntent till `StoreGeofenceReceiver`. `GEOFENCE_NOT_AVAILABLE` = platsen avslagen |
| En position | `PlayCurrentLocationGateway` | `getCurrentLocation` med hög noggrannhet, högst 30 s, en position från senaste minuten duger; noggrannheten följer med till snackbaren ("inom ungefär 15 m") |
| Behörigheterna | `AndroidStoreReminderPermissions` | exakt plats, bara ungefärlig, "Tillåt alltid", notiser (behörighet, appens notiser och kanalen), platsen på |
| Registreringen | `StoreReminderRegistrar.kt` | seriell (mutex): vill det aktiva riktiga kontot något registreras det, annars tas allt bort och systemmottagaren slås av. En oförändrad uppsättning (samma konto, fingeravtryck, start och appversion) registreras inte igen vid varje processtart; `force` (efter ett systemevent och när valet slås på) gör det. Problem (`LOCATION_OFF`, `PERMISSION`, `FAILED`) sparas på kontot för sidan och prövas igen vid nästa start, ändring eller systemevent |
| Följet | `StoreReminderSchedule.kt` | startas av `SyncStarter` (en rad) vid varje processtart: geofencerna följer konto, på/av och butikerna (besöken räknas inte som ändring); ett konto som tas bort tar med sig sina platser (aldrig medan lagringen behöver återställas). Medan en butik bevakas följs också platsinställningen (`LocationSettingWatcher`, fix-08): påslagen plats registrerar om med `force`, och varje återkomst till förgrunden med platsen på kör en vanlig `sync` (en tappad uppsättning läggs in igen, en oförändrad rörs inte). Avslagen plats behöver inget: Play-tjänsterna tar bort geofencerna själva och säger det (`lost`) |
| Platsinställningen | `PlayStoreReminderPlatform.kt` `AndroidLocationSettingWatcher` | ett `callbackFlow` som bara samlas medan något bevakas: en mottagare för `LocationManager.MODE_CHANGED_ACTION` registrerad i körning (`RECEIVER_NOT_EXPORTED`; en skyddad systemsändning når den ändå) och `ProcessLifecycleOwner` ON_START; båda läser `LocationManagerCompat.isLocationEnabled`. Medan appen är cachad kan Android hålla sändningen och leverera den när processen kör igen; förgrundskollen täcker resten |
| Mottagarna | `StoreReminderReceivers.kt` | `StoreGeofenceReceiver` (inte exporterad) läser händelsen (`PlayGeofenceEventReader`, bara våra id) och lämnar den med klockslaget till arbetet. `StoreReminderSystemReceiver` (`BOOT_COMPLETED`, `MY_PACKAGE_REPLACED`) ber arbetet registrera om; den är **avslagen i manifestet** och slås bara på medan något bevakas (`ComponentSystemEventSwitch`), så en telefon som aldrig använder påminnelsen gör inget arbete alls. `PROVIDERS_CHANGED` och `MODE_CHANGED` stod tidigare här, men Android levererar dem aldrig till en manifestmottagare i en app med target 26+ (implicita sändningar utan undantag), så påminnelsen tystnade efter plats av/på tills nästa processtart (granskningen av 0.8.0); nu följer `StoreReminderSchedule` platsen i körning (raden ovan). Kommer `lost` först efter att platsen redan slagits på igen (arbetet köas) registrerar `StoreReminderJob` om direkt (`registerIfLocationOn`) |
| Arbetet | `work/StoreReminderWork.kt` | `StoreReminderWorker` (expedited engångsarbete, klassnamnet behålls av consumer-rules): läget `transition` (indata `stores`, `transition`, `at`) kör kollen, `register` registrerar om, `lost` glömmer registreringen. Utdata `outcomes` (bara utfallens namn, aldrig en plats) läses av röktestets mottagare |
| Kollen | `StoreReminderCheck.kt` | för det aktiva riktiga kontot (demoläget och utloggad: aldrig; gäster: ja), valet på och butiken påslagen med plats: regeln ovan; vid "påminn" läses listan först om telefonen har nät (högst 8 s genom `RemoteCaller`, annars den sparade) och notisen postas bara om något är kvar. Besöken sparas direkt |
| Notisen | `platform/StoreReminderNotifier.kt` | kanalen `shopping`, taggen `TandemNotificationIds.STORE_REMINDER_TAG`, id per butik, rubrik "Du är nära Testbutiken" ("Du är nära butiken" om butiken försvunnit i Tandoor), text "7 saker på listan" (plural), kategori påminnelse, försvinner själv efter 2 h och vid tryck. Tryck: `AppOpenDestinations.STORE_MODE_PREFIX` + butiks-id → `ShellOpenRequest.StoreMode` → Handla med `StoreModeKey(supermarketId)`. `AndroidAccountNotifications` tar bort dem vid kontobyte |

Behörigheterna (`core:sync`:s manifest): `ACCESS_FINE_LOCATION` och `ACCESS_COARSE_LOCATION` (frågas
tillsammans, Android 12+ kräver det), `ACCESS_BACKGROUND_LOCATION`, `RECEIVE_BOOT_COMPLETED`; plats och
GPS som valfria hårdvarufunktioner. Ingen förgrundstjänst.

**Sidan (`feature/shopping/storereminder/`).** `StoreReminderScreen(state, onAction, onBack)` +
`StoreReminderViewModel` + `StoreReminderRoute`, nyckeln `StoreReminderKey` (`navigation/ShoppingKeys.kt`).
En kolumn med läsbredd (bredvid Mer på breda fönster, `ListDetailSceneStrategy.detailPane`): inledning,
brytaren (**en** TalkBack-nod med rollen brytare, "Bevakar n butiker" som levande region), högst ett kort
(nekad behörighet med "Tillåt"/"Öppna inställningar"; för "Tillåt alltid" bara inställningarna, platsen
avslagen med "Platsinställningar", en behörighet som tagits tillbaka, Play-tjänsterna vägrade), butikerna
(en knapp per butik med plats och avstånd) och att platserna stannar i telefonen. Butikens ark
(`StoreReminderSheetLayout`, "Klar" fast under det som rullar): butikens egen brytare och avståndet
(reglage 100–500 m, sparas när det släpps), när och hur platsen sparades, "Visa på kartan" (bara när en
app öppnar `geo:`, `<queries>` i feature:shoppings manifest) och "Ta bort platsen", "Jag är i butiken nu –
använd min position" och fältet för en inklistrad plats (Klar på tangentbordet sparar). Behörigheterna i
ordning och i sammanhanget: positionen frågar bara exakt plats; att slå på frågar exakt plats, visar sedan
förklaringen innan Android öppnar sidan för "Tillåt alltid", sedan notiser, och slår bara på med alla tre.
Demoläget, utan konto och utan Play-tjänster: en förklaring. Strängarna i `feature/shopping`
`strings_store_reminder.xml` (engelska och svenska), notisens i `core/sync` `strings_store_reminder.xml`.

**Skalet.** `ShellFeatures.StoreReminder(onBack)`; `ShoppingListChoice(…, onOpenStoreReminder)` ger raden
"Påminn mig nära en butik" under butikerna i butiksvalet; Mer → Inställningar har raden efter "Matsedeln i
kalendern" (`MoreScreen(storeReminderInMore)`, som bara `TandemShell` slår på, så skalets egna tester och
Mers referensbilder är oförändrade); `StoreReminderKey` i `isMorePage`.

**Röktest (`Phase5ButikSmokeTest`, billigt).** Två saker på listan; behörigheterna ges med `pm grant` (som
efter "Tillåt" och "Tillåt alltid"); Mer → "Reminder near the store" → brytaren, Testbutiken får en
inklistrad plats (påhittad, ute till havs) genom arket. Med processen borta skickar
`am broadcast -n <paket>/casa.moller.tandem.smoke.SmokeWorkerReceiver --es worker store --el store 1`
(bara i byggtypen `minified`, samma arbete som en geofence startar) en simulerad ENTER: mottagaren svarar
`data="SUCCEEDED:POSTED"`, **en** notis i kanalen `shopping` med "Testbutiken" och "2 things on the list";
en andra ENTER svarar `SUCCEEDED:SAME_VISIT` och postar inget. Emulatorn är `google_apis` (med
Play-tjänster); utan dem visar sidan förklaringen och testet säger det.

**Tester:** `GeoTextTest`, `StoreVisitsTest` (besöksregeln, radien, geofencerna, fingeravtrycket, antalet),
`PreferencesStoreReminderStoreTest`, `DatastoreFilesTest`, `StoreReminderCheckTest` (en gång per besök,
mellanrummet, tom lista, notiser av, demo/utloggad/av, butik utan plats, gäst, annat konto, läser listan med
nät), `StoreReminderRegistrarTest` (en gång, omstart/uppdatering/tvingad, tappad uppsättning, av, demo och
utloggning, annat konto, behörighet och plats av, utan Play-tjänster), `StoreReminderScheduleTest`,
`StoreReminderReceiversTest` (händelse → arbete, systemevent → registrering och platssändningarna inte,
arbetets indata som röktestets, systemmottagaren av och på), `StoreReminderScheduleTest` också med platsen av
och på medan processen lever, påslagen innan `lost` hunnit komma (tvingad), en tappad uppsättning vid
förgrunden och att inställningen bara följs medan en butik bevakas (fix-08), `StoreReminderNotifierTest` (kanal, tagg, text och plural på engelska och
svenska, tryck → butiksläget, utan behörighet eller med kanalen av), `DefaultStoreReminderRepositoryTest`,
`StoreReminderViewModelTest` (behörigheterna i ordning, nej, positionen, arket), `StoreReminderScreenTest`
(en nod för brytaren, korten, arket; ATF och referensbilder `shopping/*store_reminder*` på telefon stående och
liggande, surfplatta i båda orienteringarna, mörkt, svenska, teckenstorlek 2), `ShoppingScreenshotTest`/
`ShoppingAccessibilityTest` (`shopping/*store_choice_reminder*`), `ShoppingKeysTest`,
`ShellNavigationStateTest`, `OpenLaunchTest`.

**Kvar:** behöver enhet (ägaren): påminnelsen inom 200 m och en gång per besök utomhus, batteri under 1 % per
dag (Inställningar → Batteri efter ett dygn med två bevakade butiker), och **platsen av och på igen medan
appen lever** (appen i bakgrunden, plats av, plats på, gå till butiken: påminnelsen ska komma utan att appen
öppnats; fix-08). Behörighetssidan under Mer listar inte
platsen (som kalendern).
<!-- /Fas 5 butik -->

<!-- Fas 5 rss -->
## Inkorgen för recept (`:core:network`, `:core:database`, `:core:datastore`, `:core:domain`, `:core:sync`, `:feature:recipes`, `:feature:home`, `:feature:shell`, Fas 5, rss)

Plan §7 #35, §8.4 ("RSS-inkorg"), §10 Fas 5 ("ett inlägg i en vald kategori kan importeras med två
tryck via samma granskningsvy som #18"), §4.5 (inget serverspecifikt: en **allmän Miniflux-klient**,
adress och nyckel anges av användaren), §5.4 (eget skydd), §5.5 (nyckeln krypterad). Ingen ny notiskanal
(ingen notis om nya inlägg). "Klart när" står i "Fas 5 – läge". Fakta i
`api-schema/fixtures/miniflux/2.3.4/FACTS.md` (`MinifluxContractTest`, eget arbetsflöde
`miniflux-contract.yml`). Vanliga RSS/Atom-flöden direkt i appen byggs **inte** nu (kräver en egen
XML-läsare med storleks- och tidsgränser; står i "Kvar").

**Två tryck.** Tryck 1: ett inlägg i inkorgen (eller på Idag) öppnar förhandsvisningen. Tryck 2:
**Importera** öppnar `RecipeImportKey(sharedText = inläggets url, inboxEntryId, autoImport = true)`;
importens ViewModel hämtar länken direkt (en gång, inte igen efter rotation eller processdöd, aldrig
över ett sparat AI-svar), så nästa vy är granskningen (#18). "Öppna i redigeraren" anropar
`RecipeInboxRepository.markImported(id)` (`NonCancellable`, skärmen stängs): inlägget står som
"Importerad" och markeras läst i Miniflux om valet är på. Bevisat i `InboxViewModelTest.aPostIsImportedWithTwoTapsThroughTheImportReview`
och `RecipeImportViewModelTest.anInboxPostIsFetchedAtOnceAndMarkedImportedWhenAccepted`.

| Del | Fil | Innehåll |
|---|---|---|
| Typerna | `core/model/inbox/RecipeInbox.kt` | `InboxEntry` (id, titel, url, flöde, kategori, datum, bild, utdrag ≤ 400 tecken, `importedAt`), `InboxCategory` (olästa), `InboxSettings`, `InboxState` (`inUse`), `InboxAvailability`, `InboxProblem` |
| Gränssnittet | `core/data/inbox/RecipeInboxRepository.kt` | `state`, `entries`, `entry(id)`, `connect(url, nyckel)` (prövar `/v1/me` och kategorierna innan något sparas), `serverCategories()`, `chooseCategories`, `setMarkReadOnImport`, `setShowOnToday`, `disconnect`, `refresh(background)`, `dismiss`, `markImported`; fel som `InboxFailure`/`inboxFailure(InboxProblem)` |
| Klienten | `core/network/miniflux/MinifluxClient.kt`, `MinifluxDtos.kt`, `di/MinifluxModule.kt` | **egen OkHttp-klient** (som Open Food Facts: ingen Tandoor-interceptor, token eller cookie), en begäran åt gången per värd, 2/s, anslutning 10 s, läsning 20 s, hela anropet 30 s, inga omdirigeringar, bara https, högst 4 MB svar (läses aldrig längre). Nyckeln i `X-Auth-Token`, bara till adressen användaren angav. `GET v1/me`, `GET v1/categories?counts=true`, `GET v1/categories/{id}/entries?status=unread&order=published_at&direction=desc&limit=50`, `PUT v1/entries` `{"entry_ids","status":"read"}`. `normalize`: utan schema blir det https, `http://` nekas, en inklistrad `/v1/…` kapas, en undermapp står kvar |
| Texten | `core/domain/inbox/InboxText.kt` | utdrag i ren text ur inläggets HTML (skript, stilar och kommentarer bort, entiteter avkodade, kapat vid ett ord) och första bilden (en https-bild-enclosure, annars första `<img src>` med https); ingen HTML visas någonsin, ingen WebView |
| Tabellen | `core/database` `InboxEntryEntity`, `InboxDao`, schema 7 (`MIGRATION_6_7`) | `inbox_entry` per konto (nyckel konto + Miniflux-id): titel, url, flöde, datum, bild, utdrag, `unread`, `imported_at`, `dismissed_at`, `read_pending`. `applyRefresh` ersätter de olästa och behåller lokala märken; ett importerat stannar 30 dagar, ett med "läst" kvar att skicka stannar tills det skickats. Med i `AccountDao.deleteAccountData` |
| Inställningarna | `core/datastore` `RecipeInboxStore` (`recipe_inbox.preferences_pb`) och `RecipeInboxKeyStore` (`secure_inbox_keys.pb`) | adress, valda kategorier, brytarna, senaste uppdatering och problem per konto; **nyckeln** krypterad med samma Keystore-AEAD som kontona, bara via `useKey`, aldrig i ett tillstånd, en logg eller diagnostik, aldrig i `SavedStateHandle` (sidan håller den i minnet tills servern tagit den). Båda utanför säkerhetskopian; `retainOnly` glömmer konton som lämnat |
| Skyddet | `core/sync/inbox/MinifluxGuard.kt` | **eget**, delar inget med `SyncGuard`: nekad nyckel (401, 403 med Miniflux-JSON) stoppar tills en annan nyckel anges, 429 väntar `Retry-After` (30 s–1 h, 5 min utan), en brandväggs 403 pausar 5 min och dubblar till 2 h, fler än 3 fel på 10 min pausar **bakgrunden** i 30 min; anslutningsfel räknas aldrig. Skyddet lever i minnet, men den nekade nyckeln och 429-/403-pausen sparas också i kontots `RecipeInboxRecord` (`keyRefused`, `holdUntilMillis`, väggklocka, högst 2 h fram) och prövas före varje uppdatering, kategorihämtning och "läst" även i en ny process (fix-09; `connect` lyfter dem, `RecipeInboxRepositoryTest` med ett nytt `MinifluxGuard` som omstart). Brytaren för bakgrunden gäller bara i processen |
| Repositoryt | `core/sync/inbox/DefaultRecipeInboxRepository.kt` | Room + inställningarna + nyckeln; varje Miniflux-anrop genom skyddet (aldrig `RemoteCaller`); en uppdatering i taget (mutex): först de väntande "läst", sedan de valda kategoriernas olästa (en borttagen kategori, 400, hoppas över; ett annat fel lämnar cachen orörd och sparas som problem). "Läst" sparas först och skickas sedan i appens scope (offline vid nästa uppdatering). Byte av server tömmer cachen |
| Demo | `core/sync/inbox/DemoInbox.kt` | tre inlägg på appens språk (example.com), "läst" och import bara i minnet, inget nät |
| Följet och arbetet | `core/sync/inbox/RecipeInboxSchedule.kt`, `work/RecipeInboxWork.kt` | `SyncStarter` startar följet (en rad): `RecipeInboxWorker` periodiskt **var 4:e timme** med nätkrav och backoff 30 min (`tandem.recipe_inbox`, KEEP) bara medan ett riktigt konto har inkorgen på; av, utloggad och demo avbryter. `AccountRemovalHook` (ingen servertoken behövs): nyckel, val och inlägg bort när kontot lämnar telefonen |

**Skärmarna (`feature/recipes/inbox/`).** `InboxScreen(state, onAction, onBack, onOpenSettings)` +
`InboxViewModel` (assisted, `RecipeInboxKey(entryId)`) + `InboxRoute`: inläggen i en kolumn med läsbredd
(telefon och surfplatta), varje rad **en** TalkBack-nod (`MediaRow`: bild, titel, "flöde · datum",
"Importerad"), dra för att uppdatera, uppdateras när skärmen öppnas; ett misslyckat försök visar
varför ovanför inläggen som står kvar; gäst (läsa, inte importera), demo, tomt och "inte inställd" (med
"Ställ in"). Förhandsvisningen är ett bottenark (`InboxPreviewContent`: bild, titel, källa, utdrag;
"Importera" fast under det som rullar, "Markera som läst", "Öppna i webbläsaren"). Inställningarna
(`InboxSettingsScreen` + `InboxSettingsViewModel` + `InboxSettingsRoute`, `RecipeInboxSettingsKey`):
adress och API-nyckel (dold, visa/dölj) med "Anslut", kategorierna som kryssrutor (en nod per kategori,
olästa), "Spara kategorier", brytarna "Markera som läst efter import" (på) och "Visa på Idag" (på),
"Koppla från" (frågar först), demo och utan konto en förklaring. Strängarna i `strings_inbox.xml`.

**Vägarna in.** Recept: inkorgsknappen i verktygsraden med antalet nya (`InboxEntryViewModel`, bara när
inkorgen är inställd, också för gäster). Idag: "Nytt i inkorgen" (`TodayInboxViewModel`, högst tre nya,
ett tryck öppnar förhandsvisningen) och raden i "Anpassa Idag" (bara när inkorgen är inställd; samma
val som "Visa på Idag"). Mer → Inställningar: raden efter "Påminnelse nära butiken"
(`MoreScreen(recipeInboxInMore)`, som bara `TandemShell` slår på). Skalet: `ShellFeatures.RecipeInbox`
och `RecipeInboxSettings`, `Today(onOpenInbox)`, `Recipes(onOpenInbox)`; inkorgen ligger på Recept-fliken,
importen läggs ovanpå (tillbaka = inkorgen), inställningarna är en Mer-sida (`isMorePage`).

**Tester:** `MinifluxClientTest` (mot inspelningarna från Miniflux 2.3.4: nyckeln bara i sin header,
frågorna, typade fel, storleksgränsen, adressen), `InboxTextTest`, `InboxDaoTest`, `TandemMigrationTest`
(6 → 7, 1 → 7), `AccountIsolationTest`, `RecipeInboxStoresTest`, `DatastoreFilesTest`, `MinifluxGuardTest`,
`RecipeInboxRepositoryTest` (mot `FakeMiniflux` i processen: nyckeln sparas bara när servern tar den,
offline-cachen, "läst" nu eller vid nästa uppdatering, import med och utan "läst", nekad nyckel stoppar
inkorgen men aldrig Tandoors skydd och tvärtom, brytaren bara för bakgrunden, borttagen kategori,
koppla från och kontots borttagning, demo utan nät, arbetet bara medan inkorgen är på),
`InboxViewModelTest`, `InboxSettingsViewModelTest`, `RecipeImportViewModelTest`, `InboxScreenTest`
(Compose, ATF och referensbilder `inbox/*` på telefon stående och liggande, surfplatta i båda
orienteringarna, mörkt, svenska, teckenstorlek 2), `TodayInboxViewModelTest`, `TodayInboxTest`
(referensbilder `home/*today_inbox*`, `home/phone_today_customize_inbox_light_sv`).

**Kvar:** vanliga RSS/Atom-flöden utan Miniflux; en notis om nya inlägg (behövs inte för kriteriet);
importen i demoläget säger att den behöver en server (som all import); inlägg markeras "Importerad" när
granskningen godkänns, inte när receptet sparas i redigeraren. **BEHÖVER ENHET** (ägaren): mot den egna
Miniflux-servern med riktiga receptbloggar.
<!-- /Fas 5 rss -->

<!-- Fas 5 data -->
## Lås appen (`:core:model`, `:core:domain`, `:core:data`, `:core:datastore`, `:core:sync`, `:core:ui`, `:feature:shell`, `:feature:widgets`, `:app`, Fas 5, las)

Plan §5.5 ("Biometrisk lås valfritt (fas 5)"), §10 Fas 5. "Klart när" står i "Fas 5 – läge". Ingen ny
notiskanal, ingen ny tabell (två nycklar i inställningsfilen: `app_lock_enabled`, `app_lock_timeout`).

**Delarna.**
- `core:model` `AppLockSettings(enabled = false, timeout = ONE_MINUTE)`, `AppLockTimeout` (Direkt, 1,
  5, 15 min) och `AppLockStatus` (`UNKNOWN`, `OFF`, `UNLOCKED`, `LOCKED`; `allowsContent`), i
  `AppSettings.appLock`.
- `core:domain` `AppLockPolicy` (ren logik): kallstart låst, `withSettings`, `toBackground`, `tick`,
  `toForeground`, `unlocked`; `blocks(surface, status)` och `showsContent(surface, settings)` för
  `AppSurface` (appen, App Functions, larmskärmen, timernotiser, bakgrundsarbete, påminnelser,
  klockan, widgetar, rutan).
- `core:data` `AppLock` (gränssnitt): `settings`, `status`, `isLocked`, `unlockedWithinTimeout()`,
  `onUnlocked()`, `setEnabled`, `setTimeout`. Implementeras av `core:sync` `DefaultAppLock`
  (`@Singleton`, startas först i `TandemApplication.onCreate`), som följer inställningen och
  processens livscykel (`ProcessLifecycleOwner`: ON_STOP startar bakgrundstiden, ON_START tittar på
  den) och mäter med `SyncClock.elapsedMillis()` (`elapsedRealtime`: går i djupsömn, flyttas inte när
  telefonens klocka ändras). I bakgrunden låser en timer när tiden har gått, så appen är redan låst när
  den kommer tillbaka; en sovande telefon kör timern sent, därför tittar ON_START och
  `unlockedWithinTimeout()` på klockan igen. `FakeAppLock` i `core:testing`.
- `core:ui` `DeviceAuthenticator` (`rememberDeviceAuthenticator()`, `LocalDeviceAuthenticator` för
  tester): plattformens `android.hardware.biometrics.BiometricPrompt` med
  `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` (minSdk 34), `KeyguardManager.isDeviceSecure` för "har
  telefonen skärmlås". Appen ser aldrig fingeravtryck eller pinkod. Behörigheten `USE_BIOMETRIC`
  (normal, i `core:ui`:s manifest, där Lint kräver den). **Inte androidx.biometric:** 1.1.0 (senaste stabila) kräver
  `FragmentActivity` och drar in appcompat, 1.4.0 finns bara som alpha/beta (beta01 är yngre än två
  veckor); plattformens API gör samma sak från API 30.
- `:app`: `AppLockGate` runt hela `TandemApp`, `AppLockRoute`/`AppLockScreen` (låsskärmen) och
  `AppLockViewModel`; `MainActivity` håller kvar startskärmen tills låsets läge är känt och slår av
  Recents-bilden (`setRecentsScreenshotEnabled(!enabled)`, API 33+) medan låset är på. **Ingen
  FLAG_SECURE** (ägaren tar skärmbilder vid enhetstesterna).
- `:feature:shell`: Mer → **Säkerhet** → Lås appen (`AppLockKey`, `AppLockPage` med `RouteAppLockPage`
  i produktion och `NoAppLockPage` som standard i skalets tester, så Mers referensbilder är
  oförändrade), `AppLockSettingsScreen` + `AppLockSettingsViewModel`.
- `:feature:widgets`: `ShoppingWidgetState.locked`, `TonightWidgetState.locked`.

**Hur låset döljer appen.** `AppLockGate` låter innehållet ligga kvar i kompositionen (flikarnas
stackar, ett öppet ark, kokläget), men ritar det inte (`drawWithContent {}`), tar bort det ur
TalkBacks träd (`clearAndSetSemantics {}`) och lägger ett täcke som tar alla tryck över det, i appens
eget fönster, så att första bilden efter att appen kommer tillbaka aldrig visar innehållet. Själva
låsskärmen är en helskärms-`Dialog` (eget fönster, ingen dimning eller tonande), eftersom ett öppet
ark eller en dialog från innehållet är ett fönster ovanför appens: låsets fönster läggs till senare
och hamnar överst. Läget samlas med `collectAsState()` (inte livscykelmedvetet), så att låset redan är
i kompositionen när appen kommer tillbaka. Medan läget är `UNKNOWN` (inställningen läses vid en
kallstart) står startskärmen kvar. Systemets bakåt på låsskärmen lägger appen i bakgrunden.

**Vägar in.** En notis, en djuplänk, en delning till Tandem, en genväg, en widget eller rutan öppnar
`MainActivity` som vanligt; `AppViewModel` sparar förfrågan och `AppUiState.forLock(unlocked)` håller
den borta från skalet tills appen är upplåst, sedan öppnar skalet den som förut. Prompten öppnas av sig
själv när låsskärmen kommer fram och efter varje tur i bakgrunden; "Lås upp" öppnar den igen. Stängs
prompten med bakåt händer inget mer förrän användaren trycker. Har telefonen inget skärmlås (längre)
visar låsskärmen det, med "Ställ in skärmlås" och "Fortsätt utan lås" (låser upp den här gången;
utan skärmlås kan vem som helst med den öppna telefonen ställa in ett och bekräfta det, så låset
skyddar inget då). Inställningen förblir på.

**Det som aldrig väntar på låset.** Larmskärmen (`core:timer` `TimerAlarmActivity`, egen aktivitet i
egen uppgift med `showWhenLocked`), timrarnas notiser och åtgärder (Stopp, +1 min), WorkManager
(synk, utkorg, påminnelsernas koll), list-, utgångs-, måltids- och butikspåminnelserna, handsfree och
klockan (egen token). Inget av det läser `AppLock`; `AppLockSurfacesTest` läser det sammanslagna
manifestet (`android_merged_manifest`) och klasserna. Kokläget och köksskärmen låses aldrig medan de är framme, eftersom tiden
bara räknas i bakgrunden; larmskärmen framför appen räknas som förgrund (en aktivitet i processen
syns). Med "Direkt" låses appen också efter en tur till kameran, bildväljaren eller systemets
inställningar; resultatet kommer ändå fram (innehållet ligger kvar) och syns efter upplåsningen.

**Widgetar, ruta och genvägar.** Startskärmen och snabbinställningarna syns utan upplåsning, så
widgetarna och rutan "Handla" visar "Låst – öppna Tandem" (rutan: "Låst") **så länge låset är på**,
upplåst eller inte (`AppLockPolicy.showsContent`); ett tryck öppnar appen, låsskärmen och sedan listan
eller Veckan. Genvägarna till de senast lagade recepten (receptnamn) tas bort medan låset är på; de
fasta genvägarna finns kvar. Notiserna (listnotiser, påminnelser) styrs som förut av sina egna
reglage och visar sitt innehåll på telefonens låsskärm enligt telefonens inställning.

**Läsfel i inställningarna (fix-09).** `PreferencesSettingsStore.settings` ger standardvärdena (låset
av) medan filen inte kan läsas och läser om senare. Låset följer därför `SettingsStore.storedSettings`,
som bara ger det som verkligen lästs (inget under läsfelet; en korrupt fil återställs och rapporteras
som förut), så läget står kvar på `UNKNOWN` (låst). Dessutom får bara `AppLock.setEnabled(true)` i
processen slå på låset utan att låsa (`AppLockPolicy.withSettings(…, enabledInApp = true)`); låset som
slås på på något annat sätt låser. `DefaultAppLockTest`, `AppLockPolicyTest`, `PreferencesSettingsStoreTest`.

**App Functions (bana funktioner).** Anropa `AppLock.unlockedWithinTimeout()` innan en funktion läser
eller skriver användarens data, och vägra när den är `false`: den väntar tills inställningen är läst
och är sann bara när låset är av, eller användaren låste upp och appen inte har varit i bakgrunden
längre än tiden sedan dess. `AppLock.isLocked` (`StateFlow`) räcker för det som redan syns.

**Tester.** `AppLockPolicyTest` (core:domain, alla tider, kallstart, undantagen), `DefaultAppLockTest`
(core:sync, falsk klocka och testschemaläggare), `PreferencesSettingsStoreTest` (nycklarna),
`AppLockGateTest` (falsk autentiserare: innehållet dolt, prompten av sig själv, förfrågningarna efter
upplåsningen, utan skärmlås), `AppLockViewModelTest`, `AppLockSurfacesTest`, `AppLockSettingsTest`
(sidan och dess ViewModel: bekräfta först, utan skärmlås, fel), `WidgetStatesTest` och
`WidgetSessionTest` (platshållaren). Referensbilder med ATF: `app/src/test/screenshots/app/*lock*`
(`AppLockScreenshotTest`) och `feature/shell/src/test/screenshots/shell/lock_*`
(`AppLockScreenshotTest` i `:feature:shell`). Röktestet kör med låset av (standard) och är oförändrat.

**Kvar / prövas på en riktig telefon.** Att prompten inte pausar aktiviteten (då skulle den öppnas igen
vid varje återkomst; Android 11+ visar pinkoden i systemets eget fönster), att låsets fönster täcker
ett öppet ark på Samsung, och att Recents-bilden är tom.

## Enhetstestet 2026-11-14: inköpslistan och Kan laga nu (`:core:sync`, `:core:domain`, `:feature:shopping`, `:feature:home`, data)

**B7, "Handla för veckan" dubblerade kvällens måltid.** "Lägg på inköpslistan" på Idags "Ikväll"
skapade listreceptet utan koppling till måltiden, och "Handla för veckan" känner igen en måltid på
listan bara genom kopplingen (`mealplan` på listreceptet eller posten, `getMealIdsOnShoppingList`).
Rättat från båda hållen:

- `TonightShoppingAction` (feature:home) får måltidens id, och skalet skickar det till
  `RecipeShoppingRoute(mealPlanId = …)`. `RecipeShoppingViewModel` har det som andra
  `@Assisted("mealPlan")`-parameter (nyckeln `recipe-shopping-<recept>-meal-<måltid>`), lägger det i
  `RecipeShoppingRequest.mealPlanId` och räknar då den måltidens rader i knappen ("på listan", "Ta
  bort från listan"), inte receptets egna. Utkorgens CREATE av listreceptet bar redan `mealplan` och
  beroendet på måltidens CREATE (offline skapad måltid, temp-id); Tandoor 2.6.13 och 2.7.1 sparar
  `mealplan` på ett listrecept (`ShoppingWritesContractTest.aListRecipeCreatedForAMealBelongsToTheMeal`,
  körs på varje push mot båda), så kontraktstestet behövde inget nytt.
- `weekShoppingPreview` frågar core:domain `MealsOnShoppingList`: kopplade måltider (och Tandoors
  `shopping`) är på listan, och dessutom täcker varje listrecept av samma recept **utan måltid** med
  minst en oavbockad rad **en** måltid av receptet, den tidigaste i veckan. Det fångar rader från
  receptet och kokläget (kokläget vet inte vilken måltid det öppnades från), rader lagda från Idag före
  0.8.0 och en server som inte skulle skicka tillbaka kopplingen. Avbockade rader räknas inte (det
  receptet är redan handlat). `addWeekToShopping` hoppar som förut över kopplade måltider; att
  den täckta måltiden inte går att välja i förhandsvisningen räcker (regeln beror på hela veckans
  ordning, som valet inte har).
- Prov: `MealsOnShoppingListTest`, `RecipeShoppingViewModelTest.openedForAMealTheRowsAreLinkedToThatMeal`,
  `TodayRouteTest` (slotten får måltidens id) och `WeekShoppingSyncTest.aMealPutOnTheListFromTodayIsNotAddedAgain`
  mot falska 2.6.13 och 2.7.1 genom utkorgen.

**B8, tomt "Kan laga nu" vid första demostarten.** `DefaultMakeNowRepository.observe` räknade
demolägets grupper en gång när källan blev aktiv, före `DemoSeeder` hunnit skriva exempeldatan, och
nästa beräkning väntade på en skafferiändring (`PantryChanges`, som seedern inte skickar) eller en
ny bevakning efter minuten (Idags ViewModel bevakar hela tiden). Nu följer demoläget databasen:
`demoInputs` = `MakeNowDao.observeAllDetailIds` (alla lagrade recept, ny Flow-fråga utan
schemaändring; ingredienserna skrivs i samma transaktion som receptets rad) kombinerat med livsmedlen
och skafferiet, och varje ändring räknar om (`collectLatest`, ingen minutgräns i demoläget: inget nät,
några dussin recept).

Ett riktigt kontos första synk har en mildare variant: grupperna kommer från serverns `makenow`
(oberoende av telefonens data, och översikterna lagras med svaret), men "Använd upp" frågar servern
bara om hushållets utgående varor (`foods_or`), och skafferiet kanske inte är läst än. Förut kom
rättningen först efter minuten. Nu minns `Status.pantryEmpty` att läsningen skedde utan skafferi, och
den första skafferiläsningen **med** varor därefter läser om direkt (en gång per övergång, så ett
hushåll utan skafferi frågar inte oftare än förut).

Prov: `MakeNowSyncTest.demoModeStartedOnAnEmptyDatabaseGetsItsGroupsWithoutARestart` (bevakar och
räknar på tom databas, seedar sedan) och `aFirstSyncsPantryLiftsTheExpiringRecipesWithoutWaitingTheMinute`
(klockan står still; utan rättningen väntar bevakningen en minut).
<!-- /Fas 5 data -->

<!-- Fas 5 stortext -->
## Enhetstestet 2026-11-14: största text utanför kokläget (`:core:ui`, `:feature:recipes`, `:feature:home`, bana stortext)

Omgång 3 av enhetstestet körde Galaxy S21 FE med teckenstorlek och skärmzoom på max (skala 2,0,
320 × 693 dp). Flera rader bröt ord mitt i: receptvyns "Ingredienser" stod en bokstav per rad,
tolv rader högt, bredvid "Tryck för att bocka av"; "Portioner" och "4 portioner" bröts bredvid plus
och minus; receptlistans rader kapade namnet ("Banan taco…") och bröt tiden ett ord per rad; Idags
synkrad bröts bredvid "Synka nu" och karusellkorten kapade namnen (B22). Utan nät trycktes
sökningens antal "3 recept" ihop till 16 dp bredvid "Offline: söker bland recepten på enheten" (B18,
också i teckenstorlek 1,0 på 360 dp).

**Orsaken** var samma mönster överallt: en `Row` med `weight(1f)` på etiketten. En `Row` mäter
barnen utan vikt först, så ledtråden, antalet eller knappen fick sin hela bredd och etiketten det
som blev över.

**Regeln** står i docs/design/README.md "Textstorlek och radbrytning". Verktygen i
`core:ui` (`casa.moller.tandem.core.ui.layout`, filen `LabelRow.kt`):

- `LabelRow(label, trailing, modifier, gap, stackedGap, verticalAlignment, stackedAlignment,
  minLabelShare)`: en `Layout` med två innehåll. Det som står efter mäts i sin naturliga storlek (en
  rad för en text), etiketten med inneboende mått: raden behålls om etiketten bredvid får hela sin
  bredd, eller minst `minLabelShare` (0,5) av raden och aldrig mindre än sitt längsta ord. Annars
  hamnar det andra under etiketten (`stackedAlignment`, start för ledtrådar och antal, slut för
  knappar och stegare). En tom plats räknas inte. Etiketten kommer först för TalkBack i båda formerna.
  När raden behålls ritas den som den gamla `Row`en, så skärmbilderna i 412 dp och 1,0 är
  oförändrade.
- `MediaRow(leading, content, trailing, modifier, gap, endGap, stackedGap, minContentWidth)`: bild,
  texter och ikoner; får texterna mindre än `minContentWidth` (120 dp) × teckenstorleken hamnar de
  under bilden i hela bredden, med bild och ikoner på första raden.
- `scaledMaxLines(lines)` och `isLargeFontScale()`: från teckenstorlek 1,5 (`LARGE_FONT_SCALE`)
  får namn dubbelt så många rader, och Idags karusellkort blir 1,5 gånger bredare
  (`carouselCardGrowth()` i feature:home).
- `assertNoWordBreaks(vararg texts)` i `core:testing` (accessibility/): varje rad i en text slutar
  vid ett mellanslag eller efter bindestreck, snedstreck eller tankstreck, och inget kapas med
  ellips. Texter som är dolda för TalkBack (`clearAndSetSemantics`) syns bara i skärmbilderna.

Kokvyns `FirstThatFits` (feature:cook) väljer bland färdiga varianter av en knapp och flyttades inte:
ingen annan modul behövde den.

**Rättat (B22, B18):** receptvyns rubriker med ledtråd (`SectionHeading`), `ServingsStepper` och
formen, `IngredientRow` (mängden under namnet när båda inte ryms; gäller också kokläget, där den
används), `RecipeListItem` och `RecipeCard`, offline-sökningens statusrad (`StatusLine`, med
`SearchStatus` utbruten), Idags `SyncStatusCard`, `CarouselHeading` (Ofta lagade m.fl. och Kan laga
nu), `HomeRecipeCard`, `MealRow` och Går ut snart. Toppfältets statuschip ("Offline", "Demo", "Säkert
läge") tog titelns plats vid teckenstorlek 2 ("Rece…"): `AppChromeStatusChip` visar då bara ikonen i
en rund platta (`AppStatusChip(compact = true)`, TalkBack läser beskrivningen). När chippet visas
avgör skalet som förut.

**Genomgången** (samma mönster, teckenstorlek 2,0 på 320 dp, läst i koden: varje `weight(1f)`
bredvid en text, en textknapp eller ett chip): rättat i Handla (listans rader med mängd, i listan
och butiksläget, och avdelningsrubriken med "Bocka av alla"), Handla för veckan (dagarna med
"Ändra dagar", avdelningarnas antal), Planera måltid (valt recept med "Byt"), inköpsarket (raderna
med mängd, "n rader på listan" med "Ta bort"), Synk och lagring (serverns inställningar med På/Av,
lagringsraderna), påminnelsetiden, Mer (kontrollfel med "Kontrollera igen"), bannrarna för pausad
synk och utgången inloggning, och receptredigerarens portioner. Utan ändring: rader där etiketten
står bredvid bara en ikon, en brytare, en radioknapp eller ikonknappar (Veckans kort, butiksvalet,
påminnelsen nära butiken, Inställningarnas brytare, historiken), Behörigheter (läget står under
texten och knappen på egen rad) och Utseendes textstorlek (värdet mellan två knappar). Flikraden,
navigeringsfältet och kokläget hör till banan liggande; `feature:scan` (streckkodens statuschip)
ingick inte.

**Tester:** `core:ui` `LabelRowTest` (bredvid i 1,0, under i 2,0, antalet behåller sin bredd,
`MediaRow` i båda formerna, riktig textmätning med NATIVE-grafik); `feature:recipes`
`RecipesLargeTextTest` (receptvyns portioner och ingredienser, listan som rader och rutnät,
offline-sökningen; 320 × 693 dp i 2,0, ljust, mörkt och svenska) och
`RecipesOfflineSearchSmallPhoneTest` (B18 på 360 × 780 dp i 1,0); `feature:home`
`TodayLargeTextTest` (synkraden, Kan laga nu och en karusell). Alla med `assertNoWordBreaks` och
ATF. Skärmbilderna heter `*_devicetest_*`.

**Behöver enhet (ägaren):** samma skärmar på Galaxy S21 FE med största text och skärmzoom.
<!-- /Fas 5 stortext -->

<!-- Fas 5 mer -->
## Enhetstestet 2026-11-14: Behörigheter, skärmläsaren och röktestet (`:feature:shell`, `:app`, `:smoke`, mer)

**B12 – Mer → Behörigheter.** Tre nya rader efter kameran, i ett eget block
(`FeaturePermissionRows` i `PermissionsScreen.kt`), var och en med läge, varför Tandem behöver den och
"Öppna inställningar" (appens sida i Androids inställningar, `SystemSetting.APP_DETAILS`, där
Behörigheter finns):

- **Mikrofon** (`RECORD_AUDIO`): handsfree-röstkommandon. Ingen rad på en enhet utan mikrofon.
- **Kalender** (`READ_CALENDAR` och `WRITE_CALENDAR`): "Visa i telefonens kalender".
  Prenumerationslänken behöver ingen behörighet, och texten säger det.
- **Plats** (påminnelsen nära butiken): `LocationAccess.of(precise, approximate, background)` ger
  `ALWAYS` (exakt och "Tillåt alltid", det påminnelsen behöver, "Tillåtet alltid"),
  `WHILE_IN_USE` ("Bara när appen används"), `APPROXIMATE` ("Bara ungefärlig": geofences fungerar
  inte med den, också med "Tillåt alltid") och `NONE`. Utan Google Play-tjänster
  (`StoreReminderRepository.state`, `NO_PLAY_SERVICES`; det enda nya beroendet i
  `SettingsViewModel`) säger raden att påminnelsen inte finns och att platsen aldrig används, utan
  läge och knapp.

Lägena läses av skärmen vid varje återkomst (`LifecycleResumeEffect` → `RefreshPermissions` med de
nya fälten, som kameran); en rad som inte lästs än visas inte. Inget frågas på sidan: behörigheterna
frågas i funktionerna (plan §8.7). Integritetskortets "Ingen position" är ersatt: platsen används
bara av påminnelsen när den är på, och Tandem skickar den aldrig någonstans. Larmkanalens rad ändras
av banan larm (B5) och är orörd här.

Prov: `FeaturePermissionsTest` (vad raderna säger och öppnar, nivåerna, utan Play-tjänster, olästa
rader, integritetskortet), `LocationAccessTest`, `SettingsViewModelTest.theFeaturesPermissionsAreReadAgainToo`;
skärmbilder med ATF i `FeaturePermissions*ScreenshotTest` (telefon stående och liggande, surfplatta i
båda orienteringarna; ljust, mörkt med allt tillåtet, svenska, teckenstorlek 2 med ungefärlig plats,
mörkt svenskt utan Play-tjänster), rullade till platsraden (`PERMISSIONS_LOCATION_TAG`).
Referensbilder: nya `shell/devicetest_feature_permissions_*`; alla `shell/settings_*permissions*`
ändrades avsiktligt (de nya raderna i `SAMPLE_PERMISSIONS` och integritetstexten).

**B13 – skärmläsaren.** Material 3:s `ModalBottomSheet` ger skrimmet bakom arket
`contentDescription` från Compose UI:s `close_sheet`, på svenska "Stäng kalkylarket" (bibliotekets
översättning av "Close sheet"), och `SnackbarHost` läser upp panelen som `m3c_snackbar_pane_title`,
på svenska "Varning" (för "Alert"). `app/src/main/res/values-sv/strings_material.xml` ersätter dem
med "Stäng arket" och "Meddelande": appens resurser går före bibliotekens, och namnen är
bibliotekens privata (`tools:ignore="PrivateResource,ExtraTranslation"`). Engelskan är orörd.
Namnen är lästa ur Material 3 1.5.0-beta01 och Compose UI 1.12.1 (BOM 2026.09.00), AAR:erna från
Google Maven med kontrollerad SHA-1: `ModalBottomSheetKt` läser `close_sheet`, `SnackbarHostKt`
läser `m3c_snackbar_pane_title`. De övriga svenska strängarna som Material 3 läser är rätt (arket
"Ark på nedre delen av skärmen" och "Stäng/Komprimera/Utöka arket på nedre delen av skärmen",
"Handtag", "Stäng navigeringsmenyn", "Dialogruta", menyer, verktygsfält, sök, tid och datum).
`m3c_wide_navigation_rail_*` ("Stäng spår", "Navigeringsspår") är felöversatta men läses inte av
någon klass i 1.5.0-beta01 och lämnas. `MaterialStringsTest` (`:app`) läser strängarna genom
bibliotekens egna resurs-id på svenska och engelska och hittar "Stäng arket" på skrimmet i ett
riktigt `ModalBottomSheet`. **Vid uppgradering av Compose eller Material 3:** byter biblioteken
namn på strängarna kompilerar testet inte, och då letas de nya namnen upp på samma sätt.

**T1 – röktestet på en egen telefon:** se "Release-röktest", "På en egen telefon".
<!-- /Fas 5 mer -->

<!-- Fas 4 läge -->
## Fas 4 – läge (uppföljning av delstegen)

Fas 4 "Smart hushåll" byggdes i delsteg på grenen `claude/vigilant-galileo-1xv20t` efter att Fas 3
slogs ihop till `main` (PR #4, 0.5.0). De fem sista banorna (`fas4/fas3-rester`, `fas4-kvar`,
`skafferinotis`, `push`, `kok2`) plockades ihop på `fas4/samla` med alla sina commits och kom in på
`main` tillsammans; körningarna nedan gäller den samlade grenen. `fas4/integration` gjorde 0.6.0
hel, se "Integration av Fas 4 (0.6.0)".

| Delsteg | Läge | Avsnitt |
|---|---|---|
| Textigenkänning av recept i telefonen | ✅ klart 2026-11-04 (commit 79b033d), CI grön, referensbilder incheckade | "Textigenkänning av recept" |
| Inlärd butiksordning, återkommande varor, förslag på veckans matsedel | ✅ klart 2026-11-04 (commit a520d09; PR-körningen grön på a520d09, röktest grönt på 145d2f3), referensbilder incheckade | "Smarta förslag" |
| Smarta förslag enligt "Klart när" (butiksordning efter 3 turer, återkommande varor med lokal historik, autoplan med nyckelord och skafferi) | ✅ klart 2026-11-05, samlat på `fas4/samla` (PR 42117539877, röktest "OK (21 tests)" 42117538368 på 24eba18; Contract 2.6.13/2.7.1 42112553318 på 3e39331, auto-plan-steget grönt; referensbilder incheckade) | "Smarta förslag" |
| Notiser när någon i hushållet ändrar listan (bakgrundskontroll, valfri push-tjänst) | ✅ bakgrundskontrollen klar 2026-11-04 (referensbilder incheckade; CI bekräftas på main); push-tjänsten: se nästa rad | "Listnotiser" |
| Valfri snabb push (push-tjänst + UnifiedPush i appen) | ✅ klart 2026-11-05, samlat på `fas4/samla` (PR 42117539877, röktest "OK (21 tests)" 42117538368 på 24eba18; `push-service.yml` 42112572458 på 3e39331: enhetstester, imagen, integrationstest mot Tandoor 2.6.13 och 2.7.1; imagen är inte publicerad, det sker först med en `v*`-tagg) | "Push-tjänst" |
| Valfri notis när något i skafferiet går ut (+ Fas S-resten: dubbla standardplatser) | ✅ klart 2026-11-05, samlat på `fas4/samla` (PR 42117539877, röktest "OK (21 tests)" 42117538368 på 24eba18; Synk-sidans fyra bilder inspelade igen med båda nya raderna, Screenshots 42112568644) | "Notis när något går ut" |
| Komplettering 3: bevakningen jämför redigerarens och delningens fakta, Dela recept, AI-svaret överlever processen, stegfilen under R8, ägarens beslut (`fas4/komplettering-3`) | ✅ klart 2026-11-07 (PR 42316428151, röktest "OK (36 tests)" 42316428131 och Contract 42316428128 på 256a081; Tandoor-bevakning 42311637753 på 881870b, inget den prövar har ändrats sedan; inga referensbilder ändrades) | "Fas 4 komplettering 3" |
| Komplettering 2: ändringsloggen som bygget, redigeraren som webben (flaggor, delrecept, stegfiler, egna näringsvärden; `fas4/komplettering-2`) | ✅ klart 2026-11-06 (PR 42272105033, röktest "OK (34 tests)" 42272104996 och Contract 42272105108 på 41e6266; Contract med 2.6.13, 2.6.15, 2.7.1, 2.7.2 och latest 42266098925 på 821bb89, kontraktstestet oförändrat sedan; referensbilder från Screenshots 42262662432) | "Redigeraren som webben" |
| Komplettering 1: TalkBack-namn, nycklade rader, `core:sync`-felet, sidläsarens http-länk, notis när en AI-import är klar (`fas4/komplettering-1`) | ✅ klart 2026-11-06 (PR 42242196863, röktest "OK (33 tests)" 42242196902 och Contract 42242196881 på 3d34476) | "Fas 4 komplettering 1" |
| Granskningen av Fas 3 och 4, data och synk (`fas4/fix-data`) | ✅ klart 2026-11-06 (PR 42170268254, röktest "OK (27 tests)" 42170268224 och Contract 42170268319 på 1cbc113; `push-service.yml` 42165724376 på 80afbc7, sista ändringen i tjänsten) | "Fas 4-granskningen: data och synk" |
| Två recept samtidigt i kokläget | ✅ klart 2026-11-05, samlat på `fas4/samla` (PR 42117539877, röktest "OK (21 tests)" 42117538368 på 24eba18, där de nya UI-, ATF- och ViewModel-testen är med; kokbilderna från Screenshots 41998323633). Röktestets scenario kom med integrationen | "Två recept samtidigt" |
| Integration: 0.6.0 hel, sex nya röktestscenarier, rättelser, mätningar | ✅ klart 2026-11-06 på `fas4/integration`, se "Integration av Fas 4 (0.6.0)" | "Integration av Fas 4 (0.6.0)" |
| Granskningen av Fas 3 och 4: skärmarna | ✅ klart 2026-11-06 på `fas4/fix-ui` (PR 42213998889, försök 2, och röktest "OK (27 tests)" 42214020473 på 7f9ef107; Contract 42176086742, Push service 42176086762 och Release 42176086707 på 01b1c17, inget i deras sökvägar ändrades efter det) | "Granskningen av Fas 3 och 4: skärmarna (fix-ui)" |
| Granskningen av Fas 3 och 4: bygg, tjänst och dokument (`fas4/fix-bygg`) | ✅ klart 2026-11-06 (PR 42225196448 och röktest "OK (32 tests)" 42225196449 på ef7de81; Contract 42220115906, `push-service.yml` 42220115796, Tandoor-bevakning 42220115994 och torrkörning 42220115887 på d481d09, senaste ändringen av vad de prövar) | "Push-tjänst", "Tandoor-bevakning", "Release-röktest" |
| Fas 3:s rester (bana fas3-rester: WebView-läsning, ai-step-sort, ta bort bild, stegkonflikt, kJ/kcal, Anpassa Idag, widgetkontroller) | ✅ klart 2026-11-05, samlat på `fas4/samla` (PR 42117539877, röktest "OK (21 tests)" 42117538368 på 24eba18; Contract 2.6.13/2.7.1 42112553318 på 3e39331, Fas 3-resternas steg grönt; referensbilder incheckade) | "Fas 3:s rester" |

### Klart: textigenkänning av recept (2026-11-04)

`RecipeTextLayout` (`:core:domain`), `RecipeTextScanKey` + `recipetext/` (`:feature:scan`), skalet
(`ShellFeatures.Scan.onRecipeText`, `RecipeImport.onScanText`), knappen i "Importera recept",
tester och referensbilder (`scan/*recipe_text*`, importformuläret); CHANGELOG `[Unreleased]`,
ROADMAP ✅. Release 0.5.0: `main` står på release-committen `03c3597` (PR, torrkörning och röktest
gröna); taggen `v0.5.0` pushas av ägaren (proxyn i byggsessionen släpper inte igenom taggar).
### Klart: smarta förslag (2026-11-04)

Delsteget byggdes i tre bitar, var och en med egna tester, strängar (en/sv) och referensbilder:

1. **Inlärd butiksordning** (`:feature:shopping`): `LearnedAisleOrder` + `LearnedOrder`,
   `StoreModeViewModel` (besökta kategorier och "nej tack" i `SavedStateHandle`, `SaveOrder` →
   `SupermarketRepository.reorderAisles`), kortet i `StoreModeScreen` (`STORE_MODE_ORDER_TAG`),
   `ShoppingMessage.OrderSaved`. Skott `STORE_MODE_LEARNED_ORDER`, `STORE_MODE_DONE_LEARNED_ORDER`.
2. **Återkommande varor** (`:feature:shopping`): `RecurringItems.due`, `AddItemState.due`,
   "Dags igen?"-chips i `AddItemPanel` (före "Köpt nyligen"). Skottet `ADD_RECENT` visar båda.
3. **Förslag på veckans matsedel** (`:feature:mealplan`): `WeekSuggestions` + `SuggestedMeal` +
   `WeekSuggestionsState`, `WeekViewModel` (`Suggest`/`Reshuffle`/`SwapSuggestion`/
   `RemoveSuggestion`/`AcceptSuggestions`/`CancelSuggestions`, `RecipeRepository` injicerad),
   `SuggestWeekCard` + `WeekSuggestionsPanel` (`ui/WeekSuggestionsPanel.kt`), `WeekMessage.Suggested`.
   Skott `SUGGESTIONS`, `SUGGESTIONS_SAVING`, `SUGGESTIONS_NO_FREE_DAYS`; kortet syns i `WEEK*`.
<!-- /Fas 4 läge -->

<!-- Fas 4 integration -->
## Integration av Fas 4 (0.6.0)

**Vad röktestet hittade.** Det var det nya emulatorscenariot, inte enhetstesterna, som visade felet:
stänger man den **första** fliken i kokläget flyttade det andra receptet till det stängdas sida
(steg 3 av 3 blev 2 av 3). `CookRoute` samlade tillstånden positionsvis, så det kvarvarande receptet
tog över platsen och hade under en bildruta det stängda receptets tillstånd; pagern öppnades på den
sidan och skrev tillbaka den. Varje recept har nu en egen `key` runt sin ViewModel och sitt tillstånd.

**Rättat i integrationen:**

- "Laga" i Kan laga nu går genom skalets `startCooking` (`cookKeyAlongside`).
- Skalets karta över recepten per kokpost sparas med backstackarna (`CookRecipesSaver`, JSON), så
  en timernotis för andra fliken hittar sin kokpost direkt efter processdöd. Stängda poster glöms.
- `DefaultFastPushRepository`: en registrering som slagits på i samma process blev aldrig släppt
  vid utloggning eller kontobyte, och tjänsten fick aldrig veta något. Nu håller repositoryt den i
  minnet och släpper den hos distributören och tjänsten när kontot lämnas.
- `AccountNotificationCleanup`: list-, skafferi- och testnotisen försvinner med kontot.
- Timerraden på telefon rymmer två kort med receptnamn (216 dp). Kortet nummer två var avklippt
  (det gick att rulla, men tiden syntes inte).
- Haptik när en måltid lyfts och när en sida lästs i Fota recept.
- ATF på förslagsarket: orsaken utredd (se "Smarta förslag"), det liggande fönstret kör ATF igen.
- PUSH.md sa att appen godtar `http://` efter en bekräftelse (den tar bara `https://`).

**Kontrollerat utan ändring:** demoläget gör inga anrop och har ingen push (`Phase4SmokeTest`,
scenario f; `DemoAndAccountsTest`). Gäster: Veckans kort och ark visas inte och `canWrite` stoppar
`AcceptSuggestions`, butiksläget erbjuder ingen ordning och `reorderAisles` svarar `READ_ONLY`,
`OfflineFirstRecipeEditRepository` stoppar bildborttagningen. Butiksturer, "senast notifierad", snabb
push och Anpassa Idag ligger per konto i `sync_state` och försvinner med `clearAccount`; demot har
egen databas. Morgonkontrollen avbryts vid utloggning och demoläge och läser alltid det aktiva
kontot. Notiskanalerna är planens sex (`timer_alarm`, `timer_ongoing`, `shopping`, `sync_problems`,
`import_done`, då reserverad, i bruk sedan "Fas 4 komplettering 1", `meal_reminders`) plus `server`
från B18, med planens prioriteter. Alla notisfunktioner går att stänga av: lista, skafferi och snabb
push i Synk och lagring (av som standard), timers, serverversion och importen med kanalerna i systemet.

**Skärmbilder:** `cook/phone_two_{light,light_sv,dark,font2_light,ringing_dark_sv}` (Screenshots
42132430758). Inga andra skärmar ändrades; surfplattan visar timrarna i sidopanelen. De 9 bilder
som skiljer byte för byte i en ny inspelning (8 pantry, 1 books) är det kända bruset.

**Mätningen (2026-11-06, `benchmark.yml` 42136417836 på 8796c8a, emulator API 36, profilen från
Fas S-kompletteringen):**

| Mätning | 0.6.0 median (min–max) | `main` 3938396, 0.4.0 (41436092475) |
|---|---|---|
| Kallstart med profil, första bildrutan | 1 875 ms (1 377–2 845) | 2 167 ms |
| Kallstart med profil, Idag färdig | 3 986 ms (2 896–4 367) | 4 771 ms |
| Kallstart utan kompilering, första bildrutan | 1 499 ms (1 275–2 161) | 1 688 ms |
| Kallstart utan kompilering, Idag färdig | 3 241 ms (2 988–3 664) | 3 874 ms |

Svep i receptlistan: `frameDurationCpuMs` P50/P90/P99 86 / 135 / 238 ms, `frameOverrunMs` 107 / 173 /
344 ms. Kallstarten har inte blivit långsammare (skillnaden är inom löparnas spridning). 0.5.0 har
ingen egen mätning: `benchmark.yml` kördes inte på 03c3597. Profilen är oförändrad; körningen gav
en ny (41 628 regler, 10 328 för Tandems klasser, mot 39 774 / 9 479) som inte checkats in, eftersom
mätningen inte visar något behov.

**APK-storlek (`sideloadMinified`, `smoke.yml`):**

| Version | Commit | Storlek | Mot 0.6.0 |
|---|---|---|---|
| 0.4.0 | 3938396 | 77 242 081 B | +1 379 316 B |
| 0.5.0 | 03c3597 | 78 243 328 B | +378 069 B |
| 0.6.0 | 8796c8a | 78 621 397 B | |

UnifiedPush-connectorn och Fas 4:s kod är tillsammans under 0,4 MB; ML Kit dominerar som förut.

**Kvar efter 0.6.0, och varför:**

- Taggen `v0.6.0` sätts av ägaren. Först då publiceras `tandem-push`-imagen (`push-service.yml`),
  och ägaren gör paketet publikt en gång, annars går det inte att hämta ([RELEASE.md](RELEASE.md)
  avsnitt 2 steg 4).
- AI-import och stegsortering med en riktig leverantör: CI får inte anropa AI-tjänster, och
  kontraktstestet spelar in avslaget utan leverantör. Formatet verifieras av första användaren.
- Handskrivna recept (ML Kits latinska modell läser tryckt text).
- Egen tid för utgångsnotisen.
- Två recept sida vid sida på mycket breda skärmar (beslutet i "Två recept samtidigt").
- Dra och släpp i redigeraren. Bookmarklet, flera recept ur en PDF, `import_keyword`.
  Timerwidget, listval i widgeten, förhandsbilder, "Lägg till vara"-ruta. Dra måltider mellan
  veckor. Inget av detta står i planens "Klart när" för Fas 3 eller 4; det är nya funktioner, inte
  fel, och de ligger kvar i respektive avsnitt.
<!-- /Fas 4 integration -->

<!-- Fas 4 fix-ui -->
## Granskningen av Fas 3 och 4: skärmarna (fix-ui)

Rättelser i `feature/**`, `core:ui` och små block utanför (nämnda här) efter granskningen av
3938396..884cc67. Room är oförändrat (schema 6).

- **Widgetarna:** se "Widgets, snabbinställning och genvägar". Det allvarligaste felet syntes bara i
  release: R8 full mode tog bort `CheckEntryAction()`, så ett tryck på en rad gjorde ingenting.
  `ShoppingLineFormat` (`:core:domain`) skriver raden lika i listan och widgeten. Nya destinationer:
  `add-item` (`ShellOpenRequest.AddItem`, `ShellNavigationState.addItemRequested`) och `cook:<id>`
  (`ShellOpenRequest.Cook`, genom skalets `cookKeyAlongside`).
- **Veckan:** `WeekViewModel` tar `DrinkRepository` och `RecipeBookRepository`. Kandidaterna läses utan
  dryckesindexets recept (också de med bara `Vin`), och `keywordChoices` utan `Dryck`-, `Passar med`-
  och parningsnyckelord. `WeekSuggestionsState`: `servings`, `uncoveredDays`, `canSwap`, `allKeywords`
  ("Fler nyckelord" söker i alla, de tolv är snabbval). #21: `WantToCookStrip` ovanför dagarna,
  `RecipeDragPanel` med sökning bredvid rutnätet från 960 dp, `recipeDragSource` med egen MIME-typ,
  `WeekAction.DropRecipe`; TalkBack planerar samma recept genom "+". `MealPlanSheetWindowTest` sätter
  teckenskalan i konfigurationen (`RuntimeEnvironment.setFontScale`), eftersom arkets fönster går
  tillbaka till vyns densitet: bilden vid skala 2 var förut identisk med skala 1.
- **Butiksläget:** en öppning inom fyra timmar efter senaste turens start i samma butik fortsätter
  den turen (`KEY_CONTINUED_TRIP`, löst vid första bocken; "i korgen" går på den riktiga
  öppningstiden). "Ångra" tar bort avdelningen ur turen om bocken var den första i den, också när
  turen då har en avdelning kvar (annars blir den gamla kopian liggande). "Spara ordningen" går att
  ångra (`reorderAisles` med ordningen före). Slutsidan rullar (`StoreModeDone`, här och inte i
  `StateLayout`: `EmptyState` står också i lazy-rutnät där en rullande kolumn saknar höjd).
- **Importera:** sidorna ligger som cachefiler (sökvägarna i `SavedStateHandle`), en sida skickas
  som den är och flera blir en PDF med `JpegPdf`. Det är inte `android.graphics.pdf.PdfDocument`: den
  ritar genom Canvas och lagrar bilderna packade med deflate, flera gånger större än JPEG 85, så tre
  sidor kunde gå över 10 MB-gränsen. `JpegPdf` lägger JPEG-filerna orörda i PDF:en (`/DCTDecode`),
  rent JVM-testbart. `ACTION_SEND_MULTIPLE` med bilder blir `RecipeImportKey.sharedPageUris`. Den
  skickade filen ligger kvar i `cache/recipe-import/` under granskningen (`ImportFiles.previews`, en
  PDF genom `PdfRenderer`), följer med till redigeraren (`RecipeEditorKey.sourcePath`) och tas bort
  när sidan stängs; `ImportFiles.sweep` tar det en dödad process lämnat. Från 840 dp står originalet
  bredvid resultatet och formuläret, under det bakom "Visa originalet".
  **Avsteg från plan 6.5:** en länk eller en text har inget original och formuläret lämnar plats för
  resultatet, så de är en kolumn på alla bredder; WebView-läsningen förstörs när resultatet kommer.
  `PageReaderWebView`: `onRenderProcessGone` tar bort vyn och går till `PageUnavailable`, en huvudram
  som inte laddades skickas inte som sida (403/503 räknas inte, det kan vara botkontrollen), ett
  `http://`-länk laddas som `https://` (`PageReading.loadUrl`, appen tillåter ingen klartext, servern
  får länken som den var), kakor och lagring rensas också före laddningen. `problemHint`: varje
  problem har sitt eget råd. Text från "Fota recept" stannar i telefonen (`RecipeImportKey.scanned`).
  Rutten säger arbete, problem och resultat till TalkBack (`importAnnouncement`, `View.announce` som
  flyttats till `core:ui` `accessibility/`): en nod som skapas samtidigt med ändringen rapporterar inget.
- **Redigeraren:** `hasChanges` mot en baslinje i `SavedStateHandle` (en imports baslinje är ett tomt
  recept); pilen och systemets bakåt går genom `LeaveEditorDialog`. Borttaget med innehåll har
  "Ångra" (`RecipeEditorEffect.Removed`, `UndoRemove`), flytt och tomma rader sägs bara till TalkBack
  (`Announce`). Stegrader har fortfarande inget stabilt id (ett nytt steg saknar id), så fokus
  stannar på platsen; meddelandet säger vart steget gick. `foodSuggestions` under livsmedelsfältet
  (`recipes.observeFoods()`, menyn tar inte fokus), namnet trimmas när det sparas. `amountText` med
  språkets decimaltecken, högst tre decimaler, utan att utkastets värde ändras. Vid teckenskala minst
  1,5 eller under 400 dp staplas fälten (`stackedFields`); med kortare etiketter är ATF vid skala 2
  tillbaka. Under 480 dp hög med tangentbordet uppe flyttar "Spara" in i formuläret
  (`RecipeEditorLayout`, samma regel som `PantryEntryLayout`). `DiscardEditDialog` före "Släng min ändring".
- **Kokläget:** `key(activeId)` runt hela skärmen är borta: bara pagern är nycklad per recept, och
  dialogens tillstånd och `SetLocale` följer `state.recipeId`, så fliken och dess fokus står kvar.
  `CookRoute` säger vilket recept som visas. Vänster/höger på en flik flyttar fokus
  (`onPreviewKeyEvent`). Under `CompactHeight` står flikarna i rubrikraden, och den valda fliken bär
  sidbytet till TalkBack (`announceStep`). ✕ med två recept har "Ångra" (`CookSession.restore`, samma
  `instance`, så ViewModel kommer tillbaka) och en timer för det stängda receptet öppnar det igen.
  Timerknapparna säger receptet (`timerLabel`, `core:ui`), också skalets timerrad med två recept;
  listens höjd följer teckenskalan. Väljaren sorterar nedladdade först offline, och raden under
  sökfältet är en nod som står kvar och säger hur sökningen gick.
- **Referensbilder** (Screenshots 42170146853 och, för surfplattans Vecka efter att panelen blev 240 dp,
  42173531111, bara dessa togs): nya för Vill laga och receptpanelen, förslagsarket med få recept,
  importens sidsteg, originalet och filfelet, redigerarens 360 dp-telefon, tangentbord i landskap och
  originalet, butiksslutsidan i landskap och vid skala 2, "Fota recept" i landskap och vid skala 2,
  timerraden med två recept. Avsiktligt ändrade: Veckans surfplatta, förslagsarket, redigeraren,
  importen, butikens inlärda ordning, tvåreceptsbilderna i landskap och vid skala 2, väljaren utan
  träffar, Snabb push, Behörigheter, Om, Synk med demo, introduktionens sida och Hemmas utgångskort.
  Två recept i landskap vid skala 2 och i delad skärm (Screenshots 42210263539) tillkom sist, och de
  visade att timerkortet behövde staplas: från skala 1,5 med receptnamn får texterna kortets bredd och
  knapparna hamnar under (`TimerBarItem`), annars bröts namnet mitt i ordet och tiden försvann.
  Hemmas åtta `phone_pantry_*` och `phone_landscape_books_light` skiljer sig med känt brus och togs inte.
- **Övrigt:** `TodayCustomize` nycklar raderna och säger den nya platsen; `RecipeGrid` har plats för
  "Nytt recept" sist; "Fota recept" håller sidorna i `SavedStateHandle`, släpper knappen först när
  CameraX startat (`CameraReadyEffect`, `takePictureOr`, också kvitto och kylfoto); Hemmas kort leder
  till systemets inställningar efter ett nej (`ExpiryReminderOffer.openSettings`); gäster har ingen
  utgångsbrytare på Synk och lagring.

**Kvar efter granskningen:**

Inget är kvar härifrån. Radnycklarna och det slumpmässiga felet i `core:sync` är lösta i
"Fas 4 komplettering 1". Att inget röktest skulle trycka på en riktig widget gäller inte längre:
`Phase3SmokeTest.shoppingWidget_drawsTheList_andATapChecksTheRow` placerar widgeten i en `WidgetHost`
och trycker på en rad. `WidgetSessionTest` och mappningskontrollen i `smoke.yml` finns kvar.
<!-- /Fas 4 fix-ui -->

<!-- Fas 4 komplettering-1 -->
## Fas 4 komplettering 1

Luckor som fullständighetsgranskningen hittade och som går att täppa till utan fysisk enhet och utan
riktig AI-nyckel.

- **TalkBack på "Nytt recept", "Ny dryck" och "Ny bok":** material3 1.5.0-beta01 lägger knappens
  text i `clearAndSetSemantics {}` och ikonen saknar beskrivning, så knappen var en klickbar utan
  namn. Knapparna har nu `Modifier.semantics { contentDescription = label }` som Handla och Hemma.
  `NewItemButtonsTest` läser det sammanslagna trädet, det TalkBack ser; ett test med
  `useUnmergedTree` hittar texten och ser inget fel. `Phase3SmokeTest` och `PhaseSDrinkSmokeTest`
  hittar knappen på namnet (`TandemApp.clickNodeDescribed`), inte längre på platsen: det var den
  sökningen som gjorde att felet gick förbi.
- **Redigerarens rader är nycklade:** `DraftStep.rowKey` och `DraftIngredient.rowKey` finns bara i
  utkastet. `RecipeEditorViewModel.store` ger varje rad utan nyckel nästa nummer (aldrig ett som
  använts, en borttagen rad kan komma tillbaka med "Ångra"), `SavedDraft` bär dem över processdöd,
  och de rensas innan något jämförs med utgångsläget eller lämnar redigeraren. Ingen Room-ändring.
  Halvskriven text i "Ny ingrediens" följer steget. `RecipeEditorRowsTest` visar på riktig vy och
  ViewModel att semantiknoden är densamma före och efter en flytt: fokus sitter på noden.
- **Det slumpmässiga felet i `core:sync`:** `SyncTestGraph.close` avbröt redan scopet, men `cancel()`
  väntar inte in det som kör. Hjälparen gör nu `cancelAndJoin` innan databaserna stängs
  (`closePhone`, som också telefon B i testerna med två telefoner använder; där stängdes databaserna
  med flödena igång). `SyncTestGraphTest` visar att `close` väntar in scopet.
- **Sidläsaren med en http-länk:** röktestets sidläsning delar nu länken som `http://`. Appen tillåter
  ingen klartext, så sidan nås bara om vyn verkligen får `PageReading.loadUrl`, och testet kontrollerar
  fortfarande att servern får länken som den delades.

### Notis när en AI-import är klar

Planen §8.7 "Import klar". En AI-import tar 20–30 s och användaren lämnar ofta appen under tiden.
`AiImportWatch` omger foto, PDF och AI-tolkad text (`RecipeImportSource.File`, `AiText`) i
`RemoteRecipeImportRepository`; en länk eller text svarar direkt och får ingen notis.

| Läge när importen slutar | Vad händer |
|---|---|
| Appen på skärmen | ingen notis, skärmen visar svaret |
| Appen borta, recept hittat | "Receptet är klart att granska" med receptets namn, id 1401, kanal `import_done` |
| Appen borta, misslyckad | "Receptet gick inte att läsa"; orsaken står på importskärmen |
| Användaren backade ur importen | anropet avbryts, ingen notis |
| Annat konto aktivt, eller utloggad | ingen notis; `AccountNotifications` tar också bort en öppen notis |

Ett tryck tar tillbaka appen som den lämnades, med svaret på importskärmen. Notisen försvinner också
om användaren kommer tillbaka på annat sätt. Svaret överlever att systemet dödar processen efter
notisen, se "Fas 4 komplettering 3".

**Varför en worker:** Android fryser en cachad process några sekunder efter att den lämnat skärmen.
Anropet ligger i skärmens ViewModel och svaret skulle bli liggande tills användaren kom tillbaka, så
notisen skulle aldrig komma på en riktig telefon. `ImportKeepAliveWorker` (`tandem.import.keepalive`,
expedited, kräver nätverk, högst 150 s) gör inget annat än att vänta tills `AiImportWatch` inte har
något igång; så länge den kör är processen inte cachad. Får appen slut på expedited-kvot körs den som
vanligt jobb, och då kan notisen komma senare eller först när appen öppnas.

**Tillstånd:** importen frågar inte efter `POST_NOTIFICATIONS` (planen 8.7: frågan kommer vid första
timern). Utan tillstånd postas ingenting och importen fungerar som förut. Notisen stängs av med kanalen
i systemet, liksom timers och serverversionen.

**Tester:** `AiImportWatchTest` (lägena ovan, avbruten import, väntan), `RecipeImportRepositoryTest`
(vilka källor som ger notis) och röktestet
`Phase4SmokeTest.aiImportEndsWithTheAppAway_theNotificationSaysSo_andTheResultWaits`: FakeTandoor svarar
efter 25 s, appen är borta under tiden och notisen ska komma innan appen öppnas igen.

**Kvar:** emulatorn visar att kedjan fungerar i R8-appen, men inte att processen hade frusits utan
workern. Det och kvotens gräns är inte prövade på en fysisk telefon. Mot en riktig AI-leverantör är
importen fortfarande inte prövad.
<!-- /Fas 4 komplettering-1 -->

<!-- Fas 4 komplettering-3 -->
## Fas 4 komplettering 3

Luckor som slutkontrollen hittade, godkända av ägaren. Ingen Room-ändring.

### Dela recept (`:feature:recipes`, `:core:sync`, plan §6.2, §8.6)

Receptets meny har "Dela länk" och "Dela som text". Båda går till systemets delningsark. Två rader i
menyn i stället för en rad och ett val efteråt: ett tryck mindre, och inget nytt läge på skärmen.
Fakta i `Phase4ShareContractTest` (FACTS "Fas 4: dela recept").

| Del | Var | Beteende |
|---|---|---|
| **Dela länk** | `RecipeRepository.shareLink`, `RecipeService.shareLink`, `RecipeDetailViewModel` | ett `GET /api/share-link/{id}` utan `/` när användaren trycker, aldrig i förväg och aldrig omförsök: varje anrop gör en ny länk på servern, och sökvägen utan `/` räknas för sig i proxyns logg (plan §4.1). Två tryck ger ett anrop (`fetchingShareLink`). Ett recept som inte skickats än frågar inte servern alls |
| **Vem ser länken** | `RecipeRepository.observeShareLinkAvailable`, `TandoorCapabilities.plan` | inte i demoläget, inte för en gäst (403) och inte när utrymmet har `allow_sharing: false`, som nu tar bort `ServerFeature.SHARE_LINK`. Raden ligger kvar offline; svaret säger då att länken kräver anslutning och att texten går att dela |
| **Dela som text** | `RecipeShareText` | det skärmen visar just nu: namn, beskrivning, portioner, ingredienser i vald enhet, steg och receptets källa. Serverns adress är inte med. Bara det lagrade receptet behövs, så det fungerar offline, i demoläget och för en gäst |
| **Fel** | `DataProblem.SHARING_OFF`, `shareLinkFailedMessage`, `ErrorClassifier` | en 403 med fungerande token är en vägran, inget utloggat konto (`confirmForbidden`). Kroppen `{"error": "sharing_disabled"}` saknar `detail`, som annars skiljer Tandoor från en brandvägg: `ErrorClassifier` känner igen den, annars hade en vägrad länk pausat synken som "blockerad". Alla tre meddelandena säger att texten finns kvar |
| **TalkBack** | `ShareItems` | raderna namnger receptet ("Dela en länk till Pannkakor") |

**Tester:** `Phase4ShareContractTest`, `RecipeRepositoryTest`, `CapabilitiesTest`,
`RecipeDetailViewModelTest`, `RecipeShareTextTest`, `RecipeScreensTest.theDetailMenuSharesByLinkAndAsText`,
`DtoFixturesTest` och röktestet `Phase3SmokeTest.recipeShared_aLinkIsOneRequest_andTheTextNeedsNone`.
Menyn syns inte i referensbilderna, så inga bilder ändrades.

### AI-svaret överlever processen

Notisen säger "klart att granska", men svaret låg bara i `RecipeImportViewModel`, och att göra om
anropet kostar utrymmets krediter. `SavedStateHandle` räcker inte: svaret kommer ofta efter
`onSaveInstanceState`.

`AiImportWatch.whileRunning` lagrar svaret när det kommer och **före** notisen, också med appen på
skärmen, i en `sync_state`-rad (`SyncEntities.KEPT_AI_IMPORT`, JSON i `hash`, `KeptImportStore`). Raden
håller utkastet, bilderna, dubbletterna och sökvägen till fotot, aldrig en nyckel, och innehållet
loggas inte. `RecipeImportViewModel` läser den när skärmen öppnas.

| Händelse | Vad händer med raden |
|---|---|
| Svaret på ett foto, en PDF eller en AI-tolkad text kommer | skrivs. En länk eller en text är gratis att göra om och lagras inte |
| Skärmen får svaret | skrivs om med fotots sökväg och länken texten kom med |
| AI:n fördelar ingredienserna på stegen | skrivs om: det var ett betalt anrop till. "Ångra" efter processdöd finns inte |
| "Öppna i redigeraren", "Börja om" eller bakåt från granskningen | tas bort (`forgetKeptResult`, på appens scope, så att det hinner klart när skärmen försvinner) |
| Kontot byts, loggas ut eller demoläget startas | tas bort (`AccountNotificationCleanup`). Den kommer inte tillbaka med kontot |
| Skärmen lämnas på annat sätt (omval av fliken) | står kvar till nästa gång Importera recept öppnas |

Notisen öppnar `AppOpenDestinations.IMPORT_RESULT`: importen som den lämnades när den finns i stacken,
också efter processdöd, annars en ny sida som hittar svaret. Det gäller också när uppgiften svepts
bort. Fotot ligger i cachen och kan vara borta: granskningen visas då utan original. Något annat som
delas till appen väntar tills svaret är hanterat, eftersom dess import annars skulle ersätta det.
Ett utkast över 512 KB lagras inte: alla läsare av `sync_state` får betala för raden, och SQLites
markör tar omkring 2 MB per rad. Lagringen får aldrig fälla importen.

**Tester:** `AiImportWatchTest`, `KeptImportJsonTest`, `RecipeImportRepositoryTest`,
`RecipeImportViewModelTest`, `AccountNotificationCleanupTest`, `ShellNavigationStateTest` och röktestet
`Phase4SmokeTest.aiImportEndsWithTheAppAway_theNotificationSaysSo_andTheResultWaits`, som nu dödar
processen efter notisen, trycker på den och kräver svaret utan ett andra AI-anrop.

### Stegfilen under R8

`Downloads` (`:smoke`) lägger en syntetisk PDF i Hämtade filer och kör DocumentsUI som `Gallery` kör
bildväljaren: filen i senaste, annars genom lådan till Hämtade filer.
`Phase3SmokeTest.stepFile_chosenInTheSystemFilePicker_isUploadedBeforeThePatch` kräver `POST
/api/user-file/` med namn och innehåll före PATCH:en och stegets `file` med bara `{id, name}`.

### Ägarens beslut (2026-11-07)

- Sammanslagning i listvyn, "Tina ut"-påminnelse kvällen innan, pannstorlek och rutnätsvy på listan
  flyttas till Fas 5 ([ROADMAP.md](ROADMAP.md)).
- APK:n behåller alla fyra ABI, se "APK-storlek".

**Bevakningen:** `fas4.editor` och `fas4.share` står nu i `PHASES`. Redigerarens 70 fakta är lika på
2.6.15, 2.7.2 och `latest` (Tandoor-bevakning 42309088559), delningens skiljer sig på en punkt,
som står i `reviewed-changes.json` under "2.7".
<!-- /Fas 4 komplettering-3 -->

<!-- Fas 4 fas3-rester -->
## Fas 3:s rester (`:feature:recipes`, `:core:sync`, `:feature:home`, `:feature:widgets`, Fas 4, bana fas3-rester)

Det som saknades av Fas 3 (plan §10 "Fas 3", leverabler och "Klart när"; §8.4). Kontraktsfakta:
`Phase4Fas3RestContractTest` (eget steg i `contract.yml` efter Fas 3), inspelningar i
`api-schema/fixtures/<version>/fas4/fas3-rester/`, FACTS "Fas 4: Fas 3:s rester". Inget nytt
Room-schema.

| Del | Var | Innehåll |
|---|---|---|
| **#38 Sidan läses i appen** | `RecipeImportSource.Page(url, html)` (`:core:model`); `RemoteRecipeImportRepository.fromPage`; `recipeimport/PageReaderWebView.kt`, `PageReading`, `RecipeImportAction.PageLoaded/ReadPageAgain/CancelPage` | en LÄNK som servern inte kan läsa (`NOTHING_FOUND`: 400 "Connection Refused." eller 500) laddas i en WebView i appen (JavaScript bara där, inga filer, inga popup-fönster, inga tredjepartskakor, bara http(s), och en `http://`-länk laddas som `https://` eftersom appen inte tillåter klartext: `PageReading.loadUrl`, medan servern får den ursprungliga länken); varje färdig laddning (efter 1,5 s) skickar `document.documentElement.outerHTML` som `{url, data}` till `recipe-from-source` (högst 3 miljoner tecken). Servern lämnar `source_url` tom, så appen sätter länken. En sida utan recept (500) ger "Inget recept på sidan än" med "Läs sidan igen" (t.ex. efter en bekräftelse i sidan) och "Avbryt". Kakor, webblagring och cache raderas när vyn lämnar skärmen. Skärmen tar vyn som plats (`pageView`), skärmbilderna visar en platshållare |
| **#40 Fördela ingredienserna på stegen** | `RecipeImportRepository.sortIngredientsIntoSteps(draft)`, `RecipeImportService.aiStepSort`, `RecipeImportMapper.toSourceRecipe/sortedDraft`, `RecipeImportAction.SortSteps/UndoSortSteps` | knappen syns i importens resultat när utrymmet har AI-leverantör och receptet har minst två steg och en rad; texten säger att det kostar ett AI-anrop. `POST /api/ai-step-sort/?provider=<ai_default_provider.id>` med utkastet i importens form **med `order` på steg och rader** (utan `order` svarar servern 400 före leverantörskontrollen). Svaret läses lättsamt; stegens egna texter behålls, bara raderna flyttas. Ändrar AI:n antalet steg eller raderna (livsmedel, enhet, mängd) avvisas svaret (`STEP_SORT_CHANGED`). Ångra återställer |
| **Importen pausar synken** | `RemoteRecipeImportRepository` + `ImportGate` | länk, sida, foto/PDF och stegsortering körs i `ImportGate.whileImporting` (fanns men användes inte): bakgrundsanrop väntar (`SyncPause.IMPORT_RUNNING`) |
| **Ta bort bilden** | `RecipeDraft.keepImage`/`currentImageUrl`, `RecipeEditorAction.KeepImage`, `RecipeEditPayloads.imageRemoval`, `RecipeEditOutboxHandler.removeImage` | redigeraren visar receptets bild med "Ta bort bilden" ("Behåll bilden" ångrar); sparat tas bilden bort lokalt direkt och en `RECIPE_IMAGE`-rad `{"remove": true}` skickar `PUT /api/recipe/{id}/image/` med tom `image_url` (200, `image: null`; ett tomt formulär gör detsamma, en tom `image`-del ger 500, `PATCH image: null` ignoreras) |
| **Konflikt när bara ett steg ändrats** | `RecipeEditPayloads.stepsFingerprint`, `base(updatedAt, steps)` | `PATCH /api/step/{id}/` och `/api/ingredient/{id}/` flyttar **inte** receptets `updated_at`; PATCH-radens `base_snapshot` bär därför också ett SHA-256 över stegen (id, namn, instruktion, tid, ordning; raderna med id, mängd, enhet, livsmedel, anteckning, flaggor, ordning) ur den lagrade serverkopian, och avsändaren jämför med den färska. Bara serverns egen JSON räknas (har `updated_at`); äldre rader utan fingeravtryck jämförs som förut |
| **kJ/kcal** | `:core:domain` `NutritionEnergy`, `RecipeDetailViewModel` | energi i kcal visas i kJ (× 4,184) när `use_kj` är på, en typ i kJ visas i kcal när den är av; övriga värden som utrymmet angett dem |
| **Anpassa Idag** | `:core:model` `HomeLayout`, `HomeRepository.observeLayout/setLayout` (`sync_state` nyckel `home_layout`, kolumnen `hash`), `HomeAction.Customize/MoveSection/ShowSection/ResetSections`, `ui/TodayCustomize.kt` | "Anpassa Idag" under receptraderna öppnar ett ark: varje rad med brytare (en nod per rad) och flytta upp/ned; Återställ, Klar. Sparas direkt i telefonen per konto (också demo), skickas aldrig |
| **Widget och ruta** | `WidgetActions.check`, `ShoppingTileService`, `WidgetUpdater` | widgetens tryck går genom `setChecked` (outboxen, offline; `ShoppingSyncTest` visar att det skickas sedan); rutan följer listan medan den visas och `WidgetUpdater` ber rutan läsa om (`requestListeningState`) när listan ändras, så antalet stämmer direkt efter en synk; efter omstart ritar Glance widgeten ur Room vid `APPWIDGET_UPDATE` och `TandemApplication` startar `WidgetUpdater` |

**Tester:** `Phase4Fas3RestContractTest`; `RecipeImportRepositoryTest` (sida med länk, synken pausad under alla fyra anropen, stegsortering med/utan leverantör, AI som tappar ett steg, gäst, demo); `RecipeImportViewModelTest` (blockerad länk → sidan → resultat, sida utan recept, Läs igen, Avbryt, stegsortering och Ångra); `RecipeEditRepositoryTest` (konflikt vid stegändring, bilden tas bort); `NutritionEnergyTest`, `RecipeNutritionTest` (fem recept mot webbens värden per portion), `RecipeDetailViewModelTest.energyFollowsTheUsersKjPreference`; `HomeViewModelTest` (ordna, dölj, återställ; lagringsformatet), `DemoAndAccountsTest` (layouten i demoläget, inget skickas); `WidgetActionsTest`. Skärmbilder och ATF: `RecipeImportShot.PAGE*`/`RESULT_SORT*` (`feature/recipes/src/test/screenshots/import/`), `TodayCustomizeScreenshotTest` (`feature/home/src/test/screenshots/home/*customize*`).

**Kvar till senare:** stegsorteringen och AI-importen är bara prövade mot en server utan
leverantör. Röktestet täcker WebView-läsningen sedan integrationen (`Phase4SmokeTest`,
se "Release-röktest").
<!-- /Fas 4 fas3-rester -->

<!-- Fas 4 kok2 -->
## Två recept samtidigt (`:feature:cook`, `:core:timer`, Fas 4)

Plan §8.1 och §10 Fas 4 (Kitshn #433): kokläget håller två recept som flikar med gemensamma
timers. "Klart när": man kan växla mellan två kokläge-flikar, och timers från båda syns och larmar.

| Del | Fil | Innehåll |
|---|---|---|
| Sessionen (ren) | `session/CookSession.kt` | `CookSession` (1–2 `CookSessionRecipe`, vald flik, `add`/`select`/`remove`, `encode`/`decode` till en sträng), `CookSession.of(CookKey)`; `CookSessionRecipe.viewModelKey` (`cook-<id>` första gången, `cook-<id>-<n>` när ett stängt recept läggs till igen: nytt kokläge) |
| ViewModel | `session/CookSessionViewModel.kt` | vilka recept som är öppna, vald flik och receptväljaren i `SavedStateHandle` (`cook_session`, `cook_session_picker_open`, `cook_session_query`); väljaren läser de lagrade recepten (`observeRecipes`, senast lagade först, sökningen efter namn, de öppna bortfiltrerade, högst 100) bara medan den är öppen |
| Flikarna | `session/CookTabs.kt` | `CookSessionUi.of(session, states)`, `CookRecipeTabs`: namn, "Steg 2 av 6"/"Klart!", larmikon när en av receptets timers ringer; en TalkBack-nod per flik, minst 64 dp |
| Väljaren | `session/CookRecipePicker.kt` | `CookRecipePickerSheet` (ModalBottomSheet) och `CookRecipePickerContent` (rubrik och ✕, förklaring, sök, recepten som en nod var) |
| Routen | `CookRoutes.kt` `CookRoute` | en `CookViewModel` per öppet recept i samma kokpost (`hiltViewModel(key = viewModelKey)`), skärmen med `key(aktivt recept)` så pager och dialoger hör till receptet; effekter och TalkBack-meddelanden från båda; `CookAction.SetOtherRecipes` till båda |
| Skärmen | `ui/CookScreen.kt` | `CookScreen(session, onSessionAction)`: "Laga ett recept till" (+) i huvudet medan det finns plats, flikarna under huvudet, ✕ = "Sluta laga <recept>" med två recept; timers visar sitt recept (`TimerBar`/`TimerCard(showRecipe)`) när två recept är öppna eller timrarna kommer från flera recept; en timer från det andra receptet öppnar dess flik på sitt steg |
| Nyckeln | `navigation/CookKey.kt`, `navigation/CookAlongside.kt` | `CookKey(alongsideRecipeId, alongsideStep)`, `CookKey.recipeIds`, `CookPageRequest`; `cookKeyAlongside(recipeId, servings, timers, activeSource)` |
| Timers | `:core:model` `CookTimer.recipeName`, `:core:data` `TimerController.start(recipeName)`, `:core:timer` | namnet sparas i timerfilen (`recipe_name`, valfritt: äldre filer läses utan), är undertext i nedräknings- och larmnotisen, står efter etiketten i ringtjänstens notis och på låsskärmslarmet ("Pastan · 10 min (Krämig svamppasta)") |
| Skalet | `TandemShell`, `ShellNavigation`, `ShellFeatures.Cook` | "Laga" (receptvyn, Idag, Veckan, Böcker) går via `cookKeyAlongside`: har ett annat recept av samma källa en timer igång (inte klar) öppnas kokläget med båda, det receptet först (på den nyaste timerns steg) och det nya valt. `openCook` hittar en kokpost vars andra flik är timerns recept (`onCookRecipesChanged`/`cookRecipesOf`), och `CookPageRequest` väljer fliken; kartan sparas med backstackarna (`CookRecipesSaver`), så en timernotis för den andra fliken hittar sin kokpost också direkt efter processdöd. "Laga" i Kan laga nu går samma väg (`ShellFeatures.Pantry(onStartCooking)`) |

**Beteende.** Varje recept har eget steg, portioner, överstrukna rader, enheter och "Klart!"-utkast
(sin `CookViewModel`s `SavedStateHandle`), så allt överlever rotation och processdöd tillsammans
med sessionen. Med två recept stänger ✕, "Stäng utan att spara" och ett sparat "Klart!" bara det
receptet (kokläget fortsätter med det andra); systemets bakåt lämnar kokläget. "Klart!" sparar
receptets koklogg och tar bort receptets klara timers men låter det andra receptets vara. Skärmen
hålls vaken, textstorleken (A−/A+) och "alltid mörkt" gäller båda; gäster kan laga två recept
(inget sparas), demoläget läser demots recept.

**Surfplatta (beslut):** flikar på alla bredder, inte två recept sida vid sida. Tvåpanelsläget
använder redan bredden till ingredienser och timers bredvid steget; två recept bredvid varandra
skulle ge fyra paneler eller ta bort ingredienserna och den stora texten. Timers från båda syns
ändå i sidopanelen.

**Tester:** `CookSessionTest` (regler, kodning, `cookKeyAlongside`), `CookSessionViewModelTest`
(väljaren, sök, flikar, processdöd), `CookViewModelTest` (två recept med egna steg och portioner,
båda receptens timers i båda och de ringer, "Klart!" lämnar det andra receptets timers),
`CookTwoRecipesTest` (Compose: växla flik, timers med recept och ringande flik, timer från andra
receptet, stäng, lägg till, "Klart!" stänger bara receptet), `DefaultTimerControllerTest`
(`timersOfTwoRecipesSayTheirRecipeAndBothRing`), `TimerStoreTest` (`recipe_name`),
`CookTwoRecipesAccessibilityTest` (ATF). Referensbilder `cook/*two*` och `cook/*picker*` (telefon
ljust/mörkt/sv/textstorlek 2, telefon liggande, surfplatta i båda lägena); alla kokläge-bilder
spelades in igen eftersom huvudet nu har "Laga ett recept till".

På telefonen rymmer timerraden två kort med receptnamn (216 dp i stället för 168), så tiden syns
på båda utan att rulla; fler rullar inne i raden.

**Kvar till senare:** två recept sida vid sida på mycket breda skärmar (beslut ovan). Emulatorn:
`Phase4SmokeTest`, se "Release-röktest".
<!-- /Fas 4 kok2 -->

<!-- Fas 5 kok -->
## Kokläget i Fas 5 (`:feature:cook`, `:core:timer`, `:core:domain`, `:core:data`, Fas 5, bana kok)

Plan §8.1 (handsfree, pannstorlek), §8.7 och §6.5 (köksskärmsläge #41), §7 #32/#41, §10 Fas 5.
"Klart när" står i "Fas 5 – läge". Inget Room-schema ändrades.

### Handsfree (#32)

| Del | Var | Innehåll |
|---|---|---|
| Kommandon (ren) | `:core:domain` `voice/VoiceCommands` | `VoiceCommand` (NEXT, PREVIOUS, REPEAT). Hela yttrandet måste vara ett kommando efter normalisering (gemener, utan diakritiska tecken och skiljetecken, utfyllnadsord som "okej", "tack", "Tandem", "please" bort): "nästa", "nästa steg", "fortsätt", "gå vidare"; "tillbaka", "gå tillbaka", "bakåt", "föregående (steg)", "förra steget"; "upprepa", "säg igen", "läs upp", "en gång till"; engelska "next", "back", "repeat" med varianter. Samma fras två gånger räknas en gång; mer än sex ord är prat. Båda språken förstås alltid. Igenkännarens alternativ prövas i ordning |
| Gränssnitt | `:core:data` `voice/Handsfree.kt` | `VoiceCommandRecognizer` (behörighet, `availability(språk)`, `downloadLanguage`, `listenOnce`, `release`), `VoiceResult`/`VoiceFailure`/`VoiceAvailability`; `StepSpeaker` (`speak` som väntar tills texten är uppläst, `release`) |
| Android | `:core:timer` `voice/` | `AndroidVoiceCommandRecognizer`: `SpeechRecognizer.createOnDeviceSpeechRecognizer` (sedan enhetstestet 2026-11-14 med det frivilliga undantaget "Använd telefonens taltjänst", `createSpeechRecognizer`, och språk med region, se "Röst och uppläsning efter enhetstestet"). Tillgänglighet från `checkRecognitionSupport` (installerade språk → finns, språk som kan hämtas → `DOWNLOADABLE` med `triggerModelDownload`, tomma listor eller inget svar på 3 s → prövas). Ett yttrande per runda med `EXTRA_PREFER_OFFLINE` och kommandona som `EXTRA_BIASING_STRINGS`; tystnad/ingen träff → `NothingHeard`, upptagen → `BUSY`, språk saknas → `LANGUAGE_UNAVAILABLE`; efter ett fel förstörs igenkännaren och nästa runda får en ny. `AndroidStepSpeaker`: `TextToSpeech` startas vid första uppläsningen, `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK` medan den läser (`USAGE_ASSISTANT`), lämnas direkt efter. `VoiceModule` binder dem. `core:timer` är modulen för köksenhetens tjänster (timers, larm, röst) |
| Manifest | `core/timer/src/main/AndroidManifest.xml` | `RECORD_AUDIO` (frågas i sammanhanget när rösten slås på, aldrig vid start), `<queries>` för `android.speech.RecognitionService` och `TTS_SERVICE`. Ingen förgrundstjänst och ingen `FOREGROUND_SERVICE_MICROPHONE` |
| ViewModel | `feature/cook/handsfree/HandsfreeViewModel` | en per kokläge (båda recepten delar den, kommandona går till det som visas). Inställningen `AppSettings.handsfree` (`HandsfreeSettings`: på, röst, läs upp varje steg; nycklarna `handsfree_*` i inställningsfilen, av tills valt). Rösten körs bara när `listens && synlig` (routens `LifecycleResumeEffect`: resume → synlig, paus/skärm av/lämnar → inte); då kontrolleras behörighet och språk, sedan rundor: efter ord 400 ms paus, efter tystnad 150 ms, efter fel back-off 1, 2, 4, 8 s (högst 15 s), fem fel i rad → `FAILED` med "Försök igen". Uppläsning (`speaking`) avbryter rundan och mikrofonen öppnas först när texten är läst, så telefonen hör aldrig sig själv. "Upprepa" och "Läs upp" läser sidan; "läs upp varje steg" läser varje ny sida (inte den som visas när valet slås på). Språket för uppläsningen är stegets eget (`TimerDetector.guessLanguage`), annars UI:ts; igenkännaren lyssnar på UI:ts språk ("sv" → "sv-SE") |
| Volymknapparna | `feature/cook/handsfree/VolumeKeys.kt`, `ui/CookScreen` | `volumeKey(key, down, repeat, active)`: ned = nästa, upp = föregående, bara första nedtryckningen; släpp och hållen knapp sväljs (volymen ändras inte); `active` = handsfree på och ingen timer ringer, annars ändrar knapparna volymen som vanligt. Kokläget ber om fokus igen när handsfree slås på och när arket stängs (knapparna når bara en fokuserad Compose-nod) |
| UI | `feature/cook/handsfree/HandsfreeUi.kt` | `HandsfreeButton` (64 dp, mellan Föregående och Nästa, tonal när på, tillstånd "På/Av"), `HandsfreeBar` (lyssningsindikatorn under huvudet: volymknapparna, "Lyssnar – säg ”nästa”, ”tillbaka” eller ”upprepa”", "Hörde ”nästa”", "Läser upp steget", mikrofonen behövs med "Tillåt"/appens inställningar efter ett nej, språket kan hämtas, igenkänning saknas i telefonen, försöker igen, "Försök igen"; alltid "Läs upp"; en rad i korta fönster), `HandsfreeSheet`/`HandsfreeSheetContent` (huvudbrytaren, röstkommandon, läs upp varje steg, "Säg så här"; "Klar" fast under rullande innehåll). Utan `handsfree` ritas kokläget som före Fas 5 |

### Köksskärmen (#41)

`KitchenKey` (`FullScreenDestination`, döljer navigeringen på alla bredder), `KitchenRoute`,
`KitchenScreen`, `KitchenViewModel` i `feature/cook/kitchen/`. Data: `HomeRepository.observeUpcomingMeals`
(samma som Idag: i telefonen, offline och i demoläget) och `TimerController.timers` (inte klara,
ringande först). Skärmen tvingar mörkt tema och ljusa systemikoner (`DarkSystemBars`), håller skärmen
på (`KeepScreenOn`, båda räknas per fönster, så allt återställs när den lämnas, också när kokläget
öppnas ovanpå), och har en egen typografi där timrarnas nedräkning är `displayLarge`. Klockan
(`DateFormat.getTimeFormat`: telefonens 12/24 h) tickar en gång i minuten, timrarna en gång i
sekunden och bara medan en timer visas; ViewModel tickar inte. En kolumn på telefon och surfplatta
stående (måltider, timers, i morgon), två kolumner från 840 dp eller från 600 dp liggande (timers
till vänster, måltider till höger). "Laga" öppnar kokläget med planerade portioner ovanpå
köksskärmen (bakåt kommer tillbaka), en timer öppnar sitt kokläge som timerlistan. Ingångar:
"Köksskärm" i Idags toppfält (ikon på telefon, knapp med text från 600 dp, `TODAY_KITCHEN_TAG`) och
Mer → Köksskärm (`MoreScreen(onOpenKitchen)`); skalet: `ShellFeatures.Kitchen`, `entry<KitchenKey>`.

**Tre timmar i CI:** `KitchenScreenTest.threeHoursWithTheScreenOn` kör skärmen med en riktig
tickande klocka (testets bildklocka) i tre timmar: måltiderna ritas aldrig om, klockan högst en
gång per minut, timrarna högst en gång per sekund, skärmen hålls på hela tiden och släpps när
skärmen lämnas (`LocalKitchenRecompositions` är testets krok, en tom funktion i appen).
`KitchenViewModelTest.threeHoursOnTheCounterChangeNothing`: inget nytt tillstånd och fortfarande en
prenumeration på matsedeln efter tre timmar. Ägarens prov på en riktig surfplatta återstår.

**Två recept sida vid sida (öppen punkt från 0.6.0), beslut:** fortfarande flikar på alla
bredder. Två recept bredvid varandra halverar stegtexten, som ska vara stor i köket, och
sidopanelen visar redan båda receptens timers. Köksskärmen visar dessutom alla timers och dagens
recept på en gång. Frågan tas upp igen om ägaren efter köksprovet vill ha det.

### Pannstorlek (plan §8.1)

`:core:domain` `scaling/PanScaling`: `(ny / gammal)²` avrundat till två decimaler halvt uppåt,
som Tandoors webb (vue3 `RecipeScalingDialog.changeDiameter`, samma i 2.6.13 och 2.7.1: webben
sätter portionerna till `servings × faktor`), 1.0 utan form (`diameter` ≤ 0), formen 1–200 i
receptets enhet (`diameter_text`, annars "cm"). Appen multiplicerar formens faktor med portionernas
(`RecipeDisplay.build(extraFactor)`), så mängderna i listan och i stegtexten skalas båda. Vald form
delas mellan receptvyn och kokläget genom `PanSizeRepository` (`:core:data`, i minnet per konto och
demo, som webben börjar nästa besök på receptets form; inget Room-schema) och sparas dessutom i
skärmens `SavedStateHandle` (processdöd). UI: receptvyn under portionerna (`DETAIL_PAN_TAG`) och
kokläget i ingredienssektionen och sidopanelen (`COOK_PAN_TAG`): "Form 20 cm" med − / +, "Skalat för
20 cm form (× 0,69)" och "Som i receptet (24 cm)". "Klart!" loggar portionerna som förut. "Lägg på
inköpslistan" i en annan form: se "Inköpslistan i vald form" nedan. Kontraktsfakta:
`Phase5PanContractTest` (FACTS "Fas 5: pannstorlek").

### Inköpslistan i vald form (komplettering 1 efter 0.7.0)

Tandoors webb sätter portionerna till `servings × faktor` när formen ändras, och "Add to shopping"
skickar sedan de portionerna (FACTS "Fas 5: pannstorlek" d); servern skalar listreceptets poster med
`servings / receptets portioner` (FACTS "Fas 2 c"). Appen gör likadant: receptvyn och kokläget ger
platsen för "Lägg på inköpslistan" den form som visas (`RecipeDetailRoute(shoppingAction = { servings,
panSize, snackbar -> … })`, `CookRoute(shoppingAction = { recipeId, servings, panSize, snackbar -> … })`,
skalet skickar den vidare som `RecipeShoppingRoute(…, panSize = …)`). `RecipeShoppingAction.Open(panSize)`
sparar formen i arkets `SavedStateHandle`; arket räknar faktorn själv ur det sparade receptet
(`PanScaling.factor`, 1.0 för receptets egen form eller ett recept utan form, och då inget sägs).
Raderna byggs med `RecipeDisplay.build(extraFactor)` som i receptet, arket visar "Skalat för 20 cm form
(× 0,69)" (`RECIPE_SHOPPING_PAN_TAG`) under portionerna, och stegaren ändrar fortfarande portionerna
(formen står kvar). "Lägg till" skickar `RecipeShoppingUiState.listServings` =
`PanScaling.listServings(servings, faktor)`: `servings × faktor` avrundat till fyra decimaler (4 × 0,69
= 2,76, inte 2,7600000000000002); outboxen och den lokala skalningen i `OfflineFirstShoppingRepository`
är oförändrade, så det fungerar offline och i demoläget. Idag och Kan laga nu skickar ingen form
(receptets egen). Tester: `PanScalingTest` (listServings), `RecipeShoppingViewModelTest` (mindre och
större form, stegaren, egen form/ingen form, nästa öppning utan form, processdöd),
`RecipeShoppingScreenTest`; skärmbilder `shopping/*recipe_shopping_tin*` (telefon ljust sv, mörkt,
teckenstorlek 2, liggande, surfplatta stående mörkt sv) och ATF i `ShoppingAccessibilityTest`; röktest
`Phase5KokSmokeTest.tinSize_addToShoppingList_inTheTinShown` (demons kladdkaka i 20 cm form: smöret
står som 69 g på Handla, inte 100 g).

### Tester

`VoiceCommandsTest`, `PanScalingTest` (`:core:domain`); `InMemoryPanSizeRepositoryTest`
(`:core:data`), `PreferencesSettingsStoreTest` (handsfree sparas); `VoicePlatformTest` (`:core:timer`:
felkoder, språklistor, ingen mikrofon, manifestet); `HandsfreeViewModelTest` (falsk igenkännare och
uppläsare: av som standard, bara synlig, kommandon och omstart, upprepa med stängd mikrofon, varje
steg, stegets språk, ingen röst, mikrofonen i sammanhanget och efter nej, språk saknas/kan hämtas,
back-off och "Försök igen", volymknapparnas regel), `CookPanViewModelTest`, `CookPanScreenTest`,
`KitchenViewModelTest`, `KitchenScreenTest` (`:feature:cook`); `RecipeDetailPanTest`,
`RecipeTinScreenshotTest` (`:feature:recipes`); `TodayKitchenTest` (`:feature:home`). Skärmbilder:
`cook/*fas5_*` (handsfree i alla lägen och arket, formen, köksskärmen; telefon ljust/mörkt/sv/textstorlek
2, telefon liggande, surfplatta i båda lägena), `recipes/phone_tall_detail_tin*`, `home/*_today_kitchen*`
och Mer-bilderna i `:feature:shell` med raden Köksskärm; ATF i `Fas5KokAccessibilityTest`,
`RecipeTinScreenshotTest`, `TodayKitchenTest`. Röktest: `Phase5KokSmokeTest` (se "Release-röktest").
<!-- /Fas 5 kok -->

<!-- Fas 5 kokvy -->
## Enhetstestet 2026-11-14: kokläget (`:feature:cook`, bana kokvy)

Ägarens enhetstest på en Galaxy S21 FE (360 × 780 dp, svenska) hittade tre fel i kokläget som CI
inte såg (emulatorn är bredare och långsammare). "Klart när" står i "Fas 5 – läge".

**B4, snabba stegbyten.** Två tryck på Nästa (eller två volym ned) inom ungefär en halv sekund gav
ett steg. Två orsaker: `CookViewModel` räknade nästa sida från `uiState`, som följer
`SavedStateHandle` en bild senare, och `PagerSync` skickade `GoToPage(settledPage)` för varje sida
pagern stannade på, också när en ny programstyrd rullning avbröt den förra och `settledPage` då
var sidan emellan. Nu läser `Next`/`Previous` sidan ur `SavedStateHandle` (`pageNow`, begränsad
till sidorna som visas), och `PagerSync` rapporterar bara en sida som användaren svept till: en
`DragInteraction.Start` sedan den senaste programstyrda rullningen. En avbruten animation som
lämnat pagern mellan två sidor rullas klart (`currentPageOffsetFraction`). Tester:
`CookViewModelQuickPagesTest` (Main är en `StandardTestDispatcher`, så skärmen släpar efter varje
åtgärd), `CookSmallPhoneTest` (två tryck och två volymknappstryck med 50 ms emellan medan sidan
animeras, två tryck i samma bild, en svepning rapporterar fortfarande sin sida).

**B6, timerytan.** På telefonen lägger `CookPhoneLayout` ut huvudet, steget och timerytan själv:
knapparna och huvudet får sin höjd först, sedan de ringande timrarna (`RingingTimers`, utanför
rullningen, med Stopp och +1 min), sedan behåller steget `MinStepHeight` = 96 dp (som kortfönstertestet) innan
varningarna och de andra timrarna (`OtherTimersAndWarnings`, rullar inuti) får sitt; timrarna
tillsammans högst 40 % av höjden som förut (33 % i korta fönster). Medan en timer ringer är varje
varning en rad (`LocalWarningsCollapsed` → `CollapsedWarning`: ikon, rubrik, pil; 64 dp, "Visa hela
varningen" för TalkBack, läget "Hopfälld"), ett tryck visar hela kortet; sidopanelen (liggande,
surfplatta) gör likadant under sina timrar, och i en kort sidopanel (liggande telefon) får timrarna
hela panelens höjd medan något ringer, så Stopp aldrig skärs av under rubriken. På telefon i
textstorlek 1,5 och uppåt ritas huvudet (flikarna i huvudet) och handsfree-raden (en rad) som i ett
kort fönster medan en timer ringer, annars får Stopp inte plats med två recept och handsfree.
Mellanrummet ovanför timerytan räknas inte in i andelen, så bilderna utan ringande timer är
oförändrade. Bordsläget lägger ringande och andra timrar ovanför
knapparna med vikt, så knapparna alltid får full höjd. `sortedForDisplay` (`:core:ui`) ordnar
ringande, sedan gående och pausade, sist klara, så en äldre klar timer aldrig skjuter en gående ur
en kort timerrad (gäller också timerlistan). Villkoren och texterna för varningarna ägs av
larmbanan; här ändrades bara hur de ritas.

**B10, sidknapparna.** `FirstThatFits` (en `SubcomposeLayout`) mäter varje variant på en rad
(`maxIntrinsicWidth`, utan semantik så att bara den som visas syns för TalkBack och testerna) och
ritar den första som får plats: pil och text, bara text, bara pilen (`PageIconButton`, 64 dp, med
texten som beskrivning). Staplade knappar vid stor text som förut. På 360 dp på svenska med
handsfree blir "Föregående" en pil och "Nästa" står kvar som text.

**Tester och bilder.** `CookSmallPhoneTest` (360 × 780 dp: B4 ovan; Stopp helt synligt ovanför
den hopfällda varningen och kvar när den öppnas, också i textstorlek 2; varningen hel utan
ringande timer; klara timrar efter gående; två recept med handsfree och ringande timer: steget minst
96 dp, timerknappen nås, Stopp och Nästa helt synliga, också i textstorlek 2; B10 i båda språken,
textstorlek 2, liggande och surfplatta), `TimerFormatTest` (ordningen). Skärmbilder `cook/*devicetest_*`
(liten telefon ljust/mörkt/svenska/textstorlek 2, två recept med handsfree, liggande, surfplatta i
båda lägena) och ATF i `CookSmallPhoneAccessibilityTest`. Omtagna, avsiktligt (B10, B6): de sex
`cook/phone_fas5_handsfree_*` där "Föregående" förut bröts på två rader, pseudospråkets
`phone_done_light_en_xa` och `phone_step_timers_light_en_xa` (lång text blir pilen) och
`phone_landscape_ringing_many_ingredients_light` (den ringande timern får hela sidopanelen).
<!-- /Fas 5 kokvy -->

<!-- Fas 5 liggande -->
## Enhetstestet 2026-11-14, omgång 3: liggande läge, flikarna och kokrubriken (`:feature:cook`, `:feature:shell`, `:core:ui`, bana liggande)

Omgång 3 på samma Galaxy S21 FE vred telefonen och ställde in största text och skärmzoom (320 ×
693 dp). "Klart när" står i "Fas 5 – läge". Inget Room-schema ändrades.

**B20, kokläget i liggande läge.** `cookLayoutFor(width, tabletop, height)` gav två delar så fort
fönstret var minst 600 dp brett; vid 780 × 360 dp tog rubriken, handsfree-raden och knappraden
nästan hela höjden och steget fick cirka 62 dp. Nu får ett fönster som är minst 600 dp brett men
under `CompactHeight` (480 dp) högt `CookLayout.SHORT_WIDE` (också en surfplatta i delad skärm
som blivit låg): till vänster (60 %) rubriken på **en** rad (namnet förkortas först, "Steg 3 av 6"
bredvid, `inlineTitle`) och steget, tätare (`CookStepPage(dense = true)`: mindre marginaler, ingen
"STEG 3"-rad eftersom rubriken säger det, stegnamnet i titleMedium); till höger (40 %)
`CookShortSideColumn` med de ringande timrarna överst, handsfree-raden, varningar och övriga timrar
(rullar inuti, timerlistan får kolumnens höjd i stället för telefonens 168 dp) och sidknapparna i
**en** rad längst ned (`PageButtons(allowStacked = false)`, en etikett som inte ryms blir pilen
enligt kokvys `FirstThatFits`). Kolumnen ger knapparna sin höjd först, sedan de ringande timrarna
(hela resten om de behöver), sedan handsfree och sist övriga. Ingredienserna står i det utfällbara
avsnittet på steget som på telefonen. Vridning byter bara layout: steget (ViewModelns sida), timrarna
och "Justera tiden" (sparat i `CookScreen`) står kvar. Sidokolumnen har taggen `cook:side-pane`
som två delar hade, så röktestets vridning hittar timrarna där.

**B21 och B22-flikar.** Se "Navigering", punkten "Kort skena och etiketter".

**K1, kokrubriken.** Vid 360 dp och teckenstorlek 2 fick namnet cirka 100 dp mellan ikonknapparna
och bröts inne i ordet ("Krämi g sv…"). `CookHeader` mäter namnets längsta ord (`TextMeasurer`,
i linjebrytningen inline också "Steg 3 av 6") och jämför med platsen mellan ✕ och åtgärderna (64 dp
var); ryms det inte flyttar Mindre text, Större text och Laga ett recept till in i en ⋮-knapp
("Fler val", `cook:more-actions`) med en meny vars rader är 64 dp. Textstorleksraderna låter menyn
vara öppen. Namnet bryts därmed bara mellan ord, högst två rader och sedan …; med plats ser rubriken
ut som förut.

**K2, timerraden.** `TimerBarItem` (`:core:ui`, används av timerlistan, telefonens timeryta, de
ringande timrarna och sidopanelerna) mäter först i prober utan semantik: knapparnas bredd och
texternas längsta ord och hela bredd. Får texterna inte sitt längsta ord och minst
`TimerInfoMinWidth` (96 dp × teckenskalan, eller hela sin bredd om den är mindre) bredvid knapparna
står de över knapparna i kortets hela bredd och knapparna radbryts under, högerställda; en ringande
timer har knapparna **överst** så att Stopp aldrig skjuts ut ur en kort yta av namnet och "Tiden är
ute!". Där det finns plats är raden som förut. Fas 4:s regel (två recept vid skala ≥ 1,5 staplas
alltid) står kvar.

**K3.** Sidknapparna använder samma `FirstThatFits` i alla layouter, också `SHORT_WIDE`, så
"Föregående" blir pilen i stället för att brytas (kokvys test i liggande läge vid skala 2 fanns
redan och gick igenom; de nya testerna täcker 780 × 360 och 693 × 320 dp på svenska). "Justera
tiden": vid kortaste eller längsta tiden är −/+ avstängd och heter "Kortare"/"Längre" i stället för
"0 s kortare".

**Tester:** `CookLandscapeTest` (layoutvalet, synliga hela rader av ett långt steg vid 780 × 360
och 693 × 320 dp, Stopp helt synligt ovanför den hopfällda varningen, två recept, vridning med öppen
dialog, timernamn utan brutna ord, sidknappar på svenska, "Justera tiden" vid gränserna, rubrikens
meny vid 360 dp och skala 2 och inga ändringar vid 412 dp), `TimerBarItemNarrowTest` (`:core:ui`),
`ShellNavigationDeviceTest` (alla fem flikar helt synliga, med namn för TalkBack, och öppnar sin
sida vid 780 × 360, 693 × 320 med skala 2 och 915 × 412 dp; inga brutna etiketter vid 320 × 693 dp
och skala 2). ATF för samma lägen.

**Referensbilder:** se raden i "Fas 5 – läge".

**På en riktig telefon återstår** (ägaren): kokläget i liggande läge med handsfree och en ringande
timer, sidomenyn med Mer i liggande läge, flikraden och kokrubriken med största text och skärmzoom.
<!-- /Fas 5 liggande -->

<!-- Fas 5 offline -->
## Enhetstestet 2026-11-14, omgång 3: offlinemarkeringarna (`:core:data`, `:core:sync`, `:feature:shell`, `:feature:home`, `:feature:recipes`, bana offline)

Omgång 3 kördes mot en riktig Tandoor 2.6.13 med flygplansläge. Kön tömdes inom några sekunder
när nätet kom tillbaka, men "Offline" stod kvar i minuter (B19): skalets chip kom från den senaste
serverkontrollen (`ShellViewModel.refreshError`, som bara görs om vid återupptagning efter 15
minuter eller med "Kontrollera igen"), och raden på Idag från Idags egen uppdatering
(`HomeViewModel`, bara när fliken skapas eller vid dra-för-att-uppdatera). Handlas banner följde
redan synkens nätpaus (`SyncStatus.pause == OFFLINE`) och försvann av sig själv. "Klart när" står
i "Fas 5 – läge". Inget Room-schema ändrades.

**En status för allt (`core:data` `sync.ServerReachability`, `core:sync` `data.DefaultServerReachability`):**

- `offline: StateFlow<Boolean>`: ett konto är aktivt och antingen saknas nätet (samma
  `ConnectivityMonitor` som synken, ingen andra callback) eller så var serverns senaste anrop ett
  anslutningsfel (`isConnectivityProblem`: inget nät, okänd värd, tidsgräns). Demoläget och inget
  konto: aldrig offline.
- `ServerContact` (core:sync, singleton i minnet) minns per konto om senaste anropet nådde
  servern. `RemoteCaller.call` och `DefaultRequestGuard.record` (klockans token) skriver dit efter
  varje skickat anrop; ett HTTP-fel räknas som ett svar. Anrop som skyddet stoppar före sändning
  räknas inte.
- `report(error)` för anrop utanför core:sync: skalets serverkontroll rapporterar sitt resultat
  (också ett lyckat), Idag rapporterar bara anslutningsfel (en uppdatering som inte var dags än
  skickar inget och säger därför inget om servern).
- **Kontroll efter återanslutning:** när nätet kommer tillbaka och serverns senaste anrop var ett
  anslutningsfel skickas `SessionRepository.refreshServerInfo` (oinloggad läsning av serverns
  inställningar, samma som skalets kontroll) efter `RECONNECT_DEBOUNCE_MILLIS` = 3 s stabilt nät.
  Ett nät som försvinner igen under väntan avbryter den (`collectLatest`), och kontrollerna ligger
  minst `MIN_CHECK_SPACING_MILLIS` = 30 s isär. `SyncGuard.check(background = true)` frågas först:
  håller skyddet tillbaka (blockerad, strypt, kretsbrytare, import) skickas inget och felet
  glöms, så att markeringen följer nätet och skyddets egen banner förklarar pausen. Utan tidigare
  fel skickas ingenting; nätet ensamt avgör.

**Var den används:**

| Var | Före | Nu |
|---|---|---|
| Skalets chip (`ShellUiState.syncOffline`) | synkens nätpaus, eller `refreshError` med anslutningsfel | synkens nätpaus eller `offline`; ett gammalt anslutningsfel i `refreshError` tas bort så fort `offline` blir falskt (Mer visar inte längre "kunde inte ansluta") |
| Skalets kontroll vid återupptagning | efter 15 min | efter 1 min medan appen är offline (`RESUME_OFFLINE_CHECK_INTERVAL_MILLIS`), annars 15 min som förut |
| Idag, raden "Offline: visar det som sparats i enheten" | Idags egen kopia av senaste uppdateringen | `offline` eller synkens nätpaus |
| Receptvyn | synkens nätpaus, eller hämtningens anslutningsfel (stod kvar tills receptet öppnades igen) | `offline` eller nätpausen; när appen är online igen läses det sparade receptet om, vilket släpper hämtningens gamla fel och hämtar en kopia som inte är färsk |
| Receptlistans sökning, "Offline: söker bland recepten på enheten" | frågade servern igen först vid nästa tangenttryck eller nätpaus | frågar igen när `offline` blir falskt; om servern ska frågas avgörs fortfarande av nätet, så en felaktig "ej nåbar" hindrar aldrig ett försök |

Handlas banner, kokloggens läge, Hemma och böckerna följer fortfarande synkens nätpaus, som redan
följde nätet.

**Tester:** `ServerReachabilityTest` (core:sync: nätet ensamt, fel sätter och svar tar bort,
`RemoteCaller` skriver till statusen, offline → online efter fördröjningen med en kontroll, en
misslyckad kontroll behåller markeringen, fladdrande nät ger inga skurar, skyddet håller tillbaka,
demoläget, annat konto), nya fall i `ShellViewModelTest`, `HomeViewModelTest`,
`RecipeDetailViewModelTest` och `RecipeListViewModelTest`; `FakeServerReachability` i core:testing.
Inga referensbilder ändrades: skärmarna är desamma, bara när markeringarna visas har ändrats.

**N1, "Ny dryck":** knappen finns och nås i sideload-bygget, i demoläget och inloggad, men inte
som gäst (gäster skriver aldrig). Vägar: **Recept → chipet "Drycker" i samlingsraden** (det fjärde
chipet efter Favoriter, Vill laga och Böcker; raden rullar i sidled och på 360 dp syns chipet
delvis eller inte alls förrän man drar raden åt vänster) **→ knappen "Ny dryck" nere till höger**
på sidan Drycker (visas när listan har laddats). Dessutom: ett recept → "Passar med" →
kopplingsväljaren, där knappen "Ny dryck" står under "Drycker" när det inte finns några drycker
än (drycken kopplas då till receptet).

**På en riktig telefon återstår** (ägaren): starta utan nät och slå på nätet med appen i
förgrunden; chipet, raden på Idag och receptvyn ska bli online inom några sekunder utan att
något rörs. Samma sak med en server som inte svarar och sedan svarar igen (då vid nästa svar,
eller vid återupptagning efter en minut).
<!-- /Fas 5 offline -->

<!-- Fas 4 ocr -->
## Textigenkänning av recept (`:feature:scan`, `:core:domain`, `:feature:recipes`, Fas 4)

ROADMAP "Fas 4": fota ett recept (en kokbokssida, ett kort, en utskrift) och läs det **i
telefonen**, utan AI-tjänst och utan att något lämnar enheten – samma bundlade ML Kit-läsare
som kvittot (`ReceiptTextEngine`, Fas S). Resultatet är text som går in i "Importera recept"
och tolkas där av `TextRecipeParser` (Fas 3, också på enheten), så användaren granskar
receptet i redigeraren innan det sparas.

| Del | Fil | Innehåll |
|---|---|---|
| Layout | `core/domain/scan/RecipeTextLayout.kt` | `paragraphs(fragments)`/`text(fragments)`: ML Kits rader grupperas i rader (samma tröskel som `ReceiptLayout`), läses vänster till höger och delas i stycken där det vertikala gapet är > 0,9 radhöjder (namn, ingredienser och steg hamnar i var sitt stycke, som `TextRecipeParser` vill ha dem); `join(pages)` slår ihop flera foton. Rent, `RecipeTextLayoutTest` |
| Nyckel | `navigation/ScanKeys.kt` `RecipeTextScanKey` (helskärm) | `ScanKeysTest` |
| ViewModel | `recipetext/RecipeTextScanViewModel.kt` | som kvittots: `ReadPage` läser av huvudtråden, sidor som text (`pages`), `preview` (första sex raderna), `NO_TEXT`/`UNREADABLE`, `Done` → `TextRead(text)`; läsaren skapas en gång och stängs med ViewModeln; gäster får `readOnly` (receptet kunde inte sparas) |
| Skärm | `RecipeTextScanScreen.kt` | kameran (eller galleriet) bredvid/över panelen som kvittot; råd, integritetstext, förhandsvisning av texten, "Ta foto"/"Ta ett foto till", "Ta bort sista fotot", "Använd texten" fast nedanför |
| Route | `RecipeTextScanRoute.kt` | kamera med behörighet i sammanhanget, bildväljaren, `ScanImages` (högst 2560 px som kvittot), `onText` |
| Skalet | `ScanRoute(onRecipeText)`, `ShellFeatures.Scan(onRecipeText)`, `entry<RecipeTextScanKey>` | texten öppnar `RecipeImportKey(sharedText)` i skannerns ställe (en öppen import ersätts) |
| Importen | `RecipeImportScreen(onScanText)`, `ShellFeatures.RecipeImport(onScanText)` | avsnittet "Fota recept" med knappen som öppnar skannern ovanpå importen |

**Tester:** `RecipeTextLayoutTest` (`:core:domain`), `RecipeTextScanViewModelTest`, `ScanScreenshotTest`
och `ScanAccessibilityTest` (`RECIPE_TEXT_*`: start, sidor, läser, ingen text, kamera nekad;
referensbilder `scan/*recipe_text*`), `ScanKeysTest`; importens referensbilder visar knappen.

**Spalter (Fas 4-granskningen):** `RecipeTextLayout` letar efter ett tomt lodrätt band, minst 0,8
radhöjder brett, med minst tre rader på var sida som delar rader. Finns det läses vänster spalt och
sedan höger; rader som korsar bandet (rubriken, en not under båda) står kvar som egna avsnitt. En
ingredienstabell där mängderna står i en egen kolumn ("2,5 dl", "vetemjöl") är inget spaltbrott.

**Kvar till senare:** handskrivna recept (ML Kits latinska modell läser tryckt text).
<!-- /Fas 4 ocr -->

<!-- Fas 4 smart -->
## Smarta förslag (`:feature:shopping`, `:feature:mealplan`, Fas 4)

ROADMAP Fas 4 "Inlärd butiksordning, återkommande varor, förslag på veckans matsedel". Allt är
lokala regler över data appen redan har (listan, historiken, matsedeln, receptöversikterna,
"Använd upp"): ingen ny Tandoor-endpoint, ingen schemaändring (butiksturerna ligger i
`sync_state`), ingenting skickas till någon tjänst förrän användaren sparar. Lane fas4-kvar
(2026-11-05) gjorde delarna klara mot plan §10 Fas 4 "Klart när".

### Inlärd butiksordning

Butiksläget (`StoreModeViewModel`) minns i vilken ordning kategorierna bockas av (första
avbockningen i varje kategori; `store-mode.visited` i `SavedStateHandle`, så ordningen överlever
rotation och processdöd som resten av turen) och sparar turen så fort två kategorier besökts:
`StoreTripRepository` (`:core:data`; `StoreTrip(supermarketId, startedAt, categoryIds)` i
`:core:model`) implementeras av `SyncStateStoreTripRepository` (`:core:sync`, Hilt-modulen
`StoreTripModule`): en `sync_state`-rad per konto (`entity = "store_trips"`, JSON i `hash`), högst
10 turer per butik och 20 butiker, samma tur (butik + start) skrivs över när den växer, demoläget
har sina egna turer i demodatabasen, en trasig rad läses som inga turer.

`StoreOrderLearning` (`:core:domain`, rent) väger ihop de senaste turerna (högst 5, var och en med
minst två av butikens kategorier): parvis majoritet (turerna med båda röstar, så en tur som hoppade
över en kategori inte flyttar den), och par som ingen tur jämfört behåller butikens ordning;
därefter byts grannar så länge det ökar överensstämmelsen. Överensstämmelsen är andelen besökta
kategorier som ligger i förslagets ordning (per tur den längsta delföljden i turens ordning,
summerat). Ett förslag ges **först efter 3 turer** och **bara när överensstämmelsen är minst 80 %**
(plan §10 Fas 4 "Klart när"), och aldrig när butikens ordning förklarar turerna lika bra: bara det
turerna motsäger flyttas. `LearnedAisleOrder.of(store, trips)` gör om det till
`LearnedOrder(supermarketId, relationIds, names, trips)`: de besökta hyllorna i den inlärda
ordningen på de platser de redan har, obesökta hyllor står kvar. Turen som pågår räknas med (dess
egen sparade kopia filtreras bort).

Kortet "Spara ordningen du handlade i?" (`CalloutCard`, `STORE_MODE_ORDER_TAG`) visas ovanför
listan och på "Allt är i korgen"-sidan, med "Spara ordningen" (`SupermarketRepository.reorderAisles`,
köas offline som andra ändringar; snackbar `ShoppingMessage.OrderSaved`) och "Nej tack" (döljs
för resten av turen, `store-mode.orderDismissed`). Gäster ser inget kort. Tandoors `order` på
`SupermarketCategoryRelation` är det som sparas – samma fält som butiksredigeringen på webben, så
ordningen syns där efter godkännandet.

Tester: `StoreOrderLearningTest` (`:core:domain`: tre turer med en felbockning var ger turens
ordning; 500 syntetiska butiker med 8–12 kategorier, upp till två överhoppade och ett grannbyte per
tur ger alltid ett förslag med ≥ 80 %; turer som inte är överens, butikens egen ordning, bara de
nyaste turerna), `LearnedAisleOrderTest`, `StoreTripRepositoryTest` (`:core:sync`),
`StoreModeViewModelTest` (tredje turen erbjuder, en eller två räcker inte, varje tur sparas,
processdöd, spara, nej tack), `ShoppingScreenTest.theLearnedOrderCardSavesOrDeclines`, skott och
tillgänglighet för `STORE_MODE_LEARNED_ORDER` och `STORE_MODE_DONE_LEARNED_ORDER` (oförändrade).

### Återkommande varor ("Dags igen?")

`RecurringItems.dueFor(history, entries, now, limit)` i `:feature:shopping` läser **alla köp
telefonen känner till**: den lokala historiken (`ShoppingRepository.observeHistory`, det som
åldrats ut ur Tandoors fönster och arkiverats av `ShoppingReader`, plan §3.5/§8.2; raderas aldrig
utom med kontot, `ShoppingSyncTest` visar arkiveringen efter fönstret) **plus avbockade rader som
ännu står kvar på listan** (inom fönstret, inte arkiverade än; `RecurringItems.purchases`, samma
rad räknas en gång). En vara som köpts minst tre gånger på olika dagar, med ett typiskt intervall
(medianen över de fem senaste köpen, medel av de två mittersta vid jämnt antal, så att en ändrad
rytm slår igenom efter ungefär tre köp) på 2–60 dagar, är "dags igen" när 80 % av
intervallet gått sedan senaste köpet, men inte när intervallet missats tre gånger om (rytmen har
upphört). Bara **oavbockade** varor på listan utesluts; mest försenad först, högst sex; namnet
stavas som senast. `ShoppingViewModel.due` kombinerar historiken med listan och `AddItemState.due`
visas som chips under "Dags igen?" före "Köpt nyligen" (som då inte upprepar samma varor) när
fältet är tomt. Samma `AddFood`-åtgärd som andra chips.

Ingen inställning och ingen lagring utöver historiken. Historiken finns bara på den här telefonen
(Tandoor visar inte avbockade rader längre än `shopping_recent_days`, högst 14 dagar), så förslagen
blir bättre ju längre appen använts.

Tester: `RecurringItemsTest` (syntetiska historiker: tre köp på sex veckor föreslås även när alla
är äldre än 14 dagar, intervall 3/7/10/14/21 dagar med en–två dagars spridning hittas inom ±3
dagar, avbockade rader på listan räknas, oavbockade utesluts, avslutad rytm),
`ShoppingViewModelTest.foodsBoughtRegularlyAreDueAgainAndLeaveTheRecentChips`.

### Förslag på veckans matsedel (autoplan, plan §8.3 #31)

Stitch-skissen `f_resl_veckan_notiser` (övre halvan) visar förslag med skafferimatchning. En
lokal rangordning av receptöversikterna appen redan har (`RecipeRepository.observeRecipes(RecipeQuery.All)`)
och "Använd upp" (`MakeNowRepository.observe`, de recept som använder något som går ut inom tre
dagar, `UseUpRanking`), lästa en gång per öppnat ark.

**Beslut: Tandoors `POST /api/auto-plan/` används inte.** Kontraktstestet
`Phase4AutoPlanContractTest` (eget steg i `contract.yml`, inspelningar i
`api-schema/fixtures/<version>/fas4/autoplan/`, FACTS "Fas 4 – auto-plan") visar på 2.6.13 och
2.7.1: svaret är 200 med ett eko av frågan (inga id för de skapade måltiderna, så "Ångra" och den
lokala matsedeln skulle behöva läsa om veckan); servern skapar en måltid per dag direkt (de syns på
webben) men **upprepar recept** när färre recept har nyckelordet än det finns dagar, och **lägger
till sju nya även om veckan redan är planerad**; inga recept ger 400 `{"error": true, "msg": "No
recipes found."}`; två nyckelord är OCH; en gäst får också köra den. Det går inte heller offline, i demoläget eller med skafferimatchning. Appen gör
därför samma sak lokalt och sparar resultatet som **vanliga måltider** (`MealPlanRepository.create`,
köas offline), som syns på webben som allt annat i matsedeln.

`WeekSuggestions` (`:feature:mealplan`, rena funktioner):

- `mainMealType(days, mealTypes)`: måltidstypen med senast klockslag (middag); utan klockslag den
  typ flest av veckans receptmåltider har, annars den sista i ordningen. Användaren kan välja en
  annan i arket.
- `freeDays`: veckans dagar från och med idag utan en sådan måltid (nästa vecka: alla sju).
- `matching(candidates, keywordIds)`: recept med **alla** valda nyckelord (som auto-plans `and`);
  `keywordChoices`: de tolv mest använda nyckelorden, valda alltid med.
- `ranked(days, candidates, now, expiring)`: inte redan i veckan; de som inte lagats de senaste 14
  dagarna före de som lagats nyligen; sedan de som använder flest varor som snart går ut (tidigast
  först); sedan `timesCooked + 2 × betyg + 1,5 för nya`.
- `suggest(..., seed, mealTypeId, keywordIds, expiring)`: ett förslag per ledig dag, **aldrig samma
  recept två gånger** (färre recept än dagar lämnar dagar tomma). Frö 0 tar de bästa i ordning;
  "Slumpa om" (frö n+1) drar samma dagar ur en pott om två kandidater per dag. `swap` byter en dag
  till nästa recept i kön (med samma nyckelord) som inte redan visas. `noKeywordMatch` när
  nyckelorden inte lämnar något men andra recept finns.

`WeekViewModel` (nu med `MakeNowRepository`): `Suggest` öppnar arket (aldrig för gäst;
`canSuggest` = får planera och veckan har en dag kvar); `SuggestMealType(id)` och
`ToggleSuggestKeyword(id)` föreslår om (valen gäller så länge Veckan är öppen); `AcceptSuggestions`
skapar `MealPlanDraft` per förslag med samma portioner som flest av veckans måltider av typen
(annars de senaste fyra veckornas, annars planeringssidans standard; `WeekSuggestionsState.servings`
med en stegare i arket), stannar vid första felet, visar `WeekMessage.Suggested(n)` och "Ångra" tar bort de
skapade. Arket (`WeekSuggestionsSheetLayout`: innehållet rullar, knapparna "Slumpa om", "Avbryt" och
"Lägg n måltider i veckan" (`WEEK_SUGGESTIONS_ACCEPT_TAG`) ligger fast under, som
`RecipeShoppingSheetLayout`): rubrik, förklaring, måltidschips (`suggestionMealTypeTag`),
nyckelordschips (`suggestionKeywordTag`), raderna (`suggestionTag(date)`): veckodag, recept, tid,
"Använder n råvaror som går ut snart" (en TalkBack-nod per rad), "Byt ut" och "Hoppa över". Kortet
`SuggestWeekCard` (`WEEK_SUGGEST_CARD_TAG`) ligger efter dagarna i agendan och tvåpanelsvyn, före
"Handla för veckan"; i rutnätet är det en textknapp i huvudet.

Tester: `WeekSuggestionsTest` (nyckelord alla måste matcha, valen, sju olika recept på nästa vecka
med vald måltid och nyckelord för 20 frön, färre recept än dagar, inget matchar, skafferiet först),
`WeekViewModelTest` (förslag/acceptera/ångra, byt/slumpa/hoppa över/avbryt, sju middagar nästa vecka
från "Vardag" sparade som måltider, vald måltidstyp, inga träffar, skafferiet), skotten
`SUGGESTIONS*` (nu med chips och skafferirader), `SUGGESTIONS_KEYWORDS` (också teckenstorlek 2),
`SUGGESTIONS_NO_KEYWORD_MATCH`, surfplatta liggande och stående (`tablet*_suggestions_keywords_*`),
tillgänglighet för alla, och `MealPlanSheetWindowTest` (`*window_week_suggestions*`: arket som
fönster på telefon stående/liggande och med teckenstorlek 2, "Lägg i veckan" syns). Det liggande
fönstertestet kör ATF. De stående gör det inte: arket fyller då fönstret och ATF:s enda fynd är
skrimets klickbara remsa ovanför arket, 1 dp hög (Robolectric har ingen statusrad; på en telefon är
remsan minst statusradens höjd). Panelens alla tillstånd ATF-kontrolleras i `MealPlanAccessibilityTest`.
<!-- /Fas 4 smart -->

<!-- Fas 4 listnotiser -->
## Listnotiser (`:core:sync`, `:feature:shell`, Fas 4)

ROADMAP Fas 4 "Notiser när någon i hushållet ändrar listan. Appen kontrollerar i bakgrunden, så
ingen extra tjänst behövs". Bygger på det som redan finns: den periodiska bakgrundssynken
(WorkManager, Inställningar → Synk i bakgrunden, 15 min som standard) läser inköpslistan och
`ShoppingReader` märker vad andra ändrat sedan sist (`ShoppingChangeBus`, samma ström som listans
egna "Anna lade till mjölk"-snackbar). Ingen ny endpoint, ingen push-tjänst, ingenting lämnar
telefonen.

- **Inställning:** `AppSettings.shoppingChangeNotifications` (av som standard; DataStore-nyckeln
  `shopping_change_notifications`, `SettingsRepository.setShoppingChangeNotifications`). Omkopplaren
  "Notis när någon ändrar listan" ligger på Mer → Synk och lagring (`SyncSettingsScreen`,
  `SettingsAction.SetShoppingNotifications`). Slås den på utan att appen får posta notiser visas
  systemdialogen i sammanhanget (`SettingsEffect.RequestNotificationPermission`, Android 13+;
  `NotificationPermissionResult` läser om `TimerCapabilities`); nekas den står en rad under
  omkopplaren som pekar på Behörigheter.
- **Insamling:** `ShoppingChangeNotifications` (`:core:sync`, startas av `SyncStarter`) lyssnar på
  bussen. Varje ändring släpps bara igenom när inställningen är på och appen inte syns
  (`AppVisibility` = `ProcessLifecycleOwner` ≥ STARTED); en läsning ger en ändring i taget, så de
  samlas i 3 s (`BATCH_WINDOW`) och blir en notis. Kommer appen upp på skärmen innan fönstret
  stängt postas inget (listan visar ändringarna själv).
- **Notisen:** `AndroidShoppingChangeNotifier` postar i kanalen `shopping` ("Inköpslistan", skapas
  vid start av `ShoppingChannelInstaller` och före varje postning), id `SHOPPING_CHANGES` = 1201 så
  en ny omgång ersätter den förra. Titel "Inköpslistan ändrades" / "n ändringar på inköpslistan",
  en rad per vara (`InboxStyle`, högst fem per sort, "och n till"), samma ordalag som listans
  snackbar; ikonen `ic_stat_tandem_shopping`. Tryck öppnar Handla via samma intent som widgetarna
  (`AppOpenDestinations` i `:core:model`, som `AppOpenIntents` i `:core:ui` nu bygger på, eftersom
  `:core:sync` inte har Compose). `ShoppingNotificationPolicy` är de rena besluten: bara med
  inställningen på, utanför skärmen, med behörighet, notiser och kanalen på; `summarize` slår ihop
  per vara (senaste ändringen vinner) och tar bort tomma namn.
- **Gäst/demo:** bussen får bara ändringar från ett riktigt konto (`ActiveSource.Remote`), så
  demoläget postar aldrig.
- **Konto:** `AccountNotificationCleanup` (`platform/AccountNotifications.kt`, startas av
  `SyncStarter`) tar bort list-, skafferi- och testnotisen och släpper insamlade ändringar när
  källan byts (konto, utloggning, demoläge), så inget ur ett hushåll ligger kvar i nästa.

Med bakgrundssynken dröjer notisen upp till synkintervallet; den snabbare vägen är den valfria
tjänsten, se "Push-tjänst".

Tester: `ShoppingNotificationPolicyTest`, `ShoppingChangeNotificationsTest` (samlas till en notis,
inget på skärmen eller med inställningen av), `SettingsViewModelTest.shoppingNotificationsAskForThePermissionWhenSwitchedOnWithoutIt`,
`PreferencesSettingsStoreTest` (rundtur). Skärmbilderna av Synk-sidan visar omkopplaren.
<!-- /Fas 4 listnotiser -->

<!-- Fas 4 skafferinotis -->
## Notis när något går ut (`:core:sync`, `:core:domain`, `:feature:pantry`, `:feature:shell`, Fas 4)

ROADMAP Fas 4 "Valfri notis när något i skafferiet går ut" (plan §8.8 "Använd upp", §8.7 kanalen
"Måltidspåminnelser"). Ingen ny endpoint och inget Room-schema: allt bygger på det lokala skafferiet
(`PantryRepository.observePantry`) och "Kan laga nu" (`MakeNowRepository`), och kontrollen körs i
telefonen.

| Del | Fil | Innehåll |
|---|---|---|
| Regler | `core/domain/pantry/ExpiryReminder.kt` | `due` (mängd > 0, går ut i dag eller i morgon, en vara per namn och dag), `summary` (en notis; `null` när allt redan sagts i dag), `recipeCount` (Kan laga nu-recept som använder varorna, inte drycker; samma räkning som Idags "Går ut snart"), `today`/`isQuiet` (21–07)/`delayUntilNext` (nästa 08.00) i enhetens tidszon. `ExpiryReminderTest`: tidszoner, midnatt, sommartid (23/25 timmars natt) |
| Kontrollen | `core/sync/pantry/PantryExpiryCheck.kt` | i ordning: inställningen (`AppSettings.pantryExpiryNotifications`, av som standard), konto (`ActiveSource.Remote`; demo och utloggad aldrig), gäst (har inget skafferi, 403), natt, appen på skärmen (`AppVisibility`; Idag/Hemma visar samma sak och varan räknas inte som sagd), behörighet/kanal (`PantryExpiryNotifier.canPost`). Med nät läses skafferiet först om det inte lästs helt de senaste 5 min (`PantrySyncStep`s regel) och Kan laga nu får uppdatera med sin egen minutregel; utan nät används det lokala. "Aldrig två gånger samma dag": `sync_state` `pantry_expiry_notified` (`window_from` = dagen, `hash` = JSON med nycklarna `namn@datum`); en ny vara samma dag ger en ny notis med hela listan, som ersätter morgonens |
| Notisen | `core/sync/platform/PantryExpiryNotifier.kt` | `AndroidPantryExpiryNotifier`: kanalen `meal_reminders` (standard, skapas vid start av `MealRemindersChannelInstaller` och före varje notis), id `TandemNotificationIds.PANTRY_EXPIRY` = 1301, rubrik "Grädde går ut i morgon – 3 recept" / "Grädde och 2 till går ut i morgon – 5 recept" / "… i dag och i morgon" (plural), en rad per vara ("Grädde, Kyl, i morgon", `InboxStyle`), ikon `ic_stat_tandem_pantry`. Tryck: `AppOpenDestinations.USE_UP` → `ShellOpenRequest.UseUp` → Mer + `MakeNowKey(useUpFirst = true)` |
| Schemat | `core/sync/work/PantryExpiryWork.kt` | `PantryExpiryWorker` (alltid `success`), `WorkManagerPantryExpiryScheduler`: unikt periodiskt arbete `tandem.pantry.expiry`, batteri inte lågt, **inget nätkrav**, första körningen nästa 08.00, `KEEP` (appstarter flyttar den inte). Varje körning sätter själv nästa (`reschedule`: `updateWork` med `setNextScheduleTimeOverride`, `ExpiryReminder.delayUntilNextRun`): nästa 08.00 lokal tid, oavsett hur sent den här startade, så sena starter inte glider och en körning som hamnar på natten inte låser fast schemat, och sommartid och resor följs. Hittade den appen på skärmen försöker den igen två timmar senare samma dag. Perioden på 24 timmar gäller bara om en körning aldrig kommer så långt. `PantryExpiryReminders` (startas av `SyncStarter`) schemalägger bara när inställningen är på och ett riktigt konto är aktivt; av, utloggning och demoläget avbryter. `PantryExpiryModule` binder allt (egen modul, `SyncModule` orörd) |
| Inställningen | `AppSettings.pantryExpiryNotifications`, `pantryExpiryOfferDismissed`; `SettingsRepository.setPantryExpiryNotifications`/`setPantryExpiryOfferDismissed`; DataStore `pantry_expiry_notifications`, `pantry_expiry_offer_dismissed` | |
| Synk och lagring | `SyncSettingsScreen` `PantryExpiryNotifications`, `SettingsAction.SetPantryExpiryNotifications` | omkopplaren "Notis när något går ut" under listnotisens; påslagen utan behörighet → systemdialogen (samma `setNotification` som listnotisen); nekad → raden om Behörigheter. Dold i demoläget som listnotisen |
| Hemma | `feature/pantry/reminder/` `ExpiryReminderViewModel`, `ExpiryReminderCard` | kortet "Vill du få en påminnelse när något går ut?" ("Slå på", "Inte nu") efter genvägarna på hela Hemma (inte på en plats) när någon post har utgångsdatum, inställningen är av och erbjudandet inte avböjts; aldrig för gäst eller i demoläget. Påslagen men utan behörighet: "Notiserna är avstängda" med "Fråga igen". Behörigheten frågas i sammanhanget (`rememberLauncherForActivityResult`); routen lägger erbjudandet i `PantryUiState.expiryReminder` |

**Beslut:** gäster får ingen notis (Tandoor ger dem inget skafferi); demoläget postar aldrig;
med Tandem på skärmen postas inget (inte bara på Hemma: Idag visar "Går ut snart"), och varan
räknas då inte som sagd; ingen egen tid i inställningarna (08.00 i enhetens tidszon, nattspärr
21–07). Fas 5 (planera): tiden väljs och schemat är ett annat, se "Påminnelser kvällen innan och
på morgonen".

**Fas S-resten: dubbla standardplatser.** Två telefoner som öppnade Hemma för första gången i
samma ögonblick kunde båda se ett tomt hushåll och skapa Kyl, Frys och Skafferi var.
Kontrollen före POST fanns redan (fix-data); nu läser `InventoryLocationOutboxHandler` dessutom
hushållets platser igen **efter** att en standardplats skapats (`olderTwin`): finns en äldre
plats med samma namn i hushållet som telefonen inte själv skapat svarar sändaren med den
(`OutboxResult.Created(äldre)`), så utkorgen skriver om det tillfälliga id:t i poster, köade
ändringar och `id_mapping`, och den nya dubbletten tas bort direkt (misslyckas det köas en
DELETE). `PantrySyncTest.twoPhonesCreatingTheDefaultsInTheSameMomentKeepTheOlderOnes` låter
telefon B tömma hela sin utkorg mellan telefon A:s kontroll och A:s POST
(`FakePantryTandoor.beforeLocationCreate`).

**Tester:** `ExpiryReminderTest` (`:core:domain`), `PantryExpiryCheckTest` (båda versionerna:
förfallna varor, samma dag, ny vara, ny dag, tidszon och midnatt, natt, inställningen,
behörigheten, skärmen, offline, gäst, demo), `PantryExpiryWorkTest` (arbetaren, begäran,
schemat följer inställningen och kontot), `PantryExpiryNotifierTest` (rubriker en/sv, kanal, id,
rader, ingen behörighet/kanal av), `ShellNavigationStateTest`, `OpenLaunchTest`,
`SettingsViewModelTest.pantryExpiryNotificationsAreOffByDefaultAndAskForThePermissionWhenSwitchedOn`,
`ExpiryReminderViewModelTest`, `PantryScreensTest` (kortets knappar), skott och ATF
`HEMMA_EXPIRY_OFFER`/`HEMMA_EXPIRY_BLOCKED` (`pantry/*expiry*`: telefon, liggande, surfplatta i
båda orienteringarna, mörkt, teckenstorlek 2, sv/en) och Synk-sidans referensbilder med den nya
omkopplaren.
<!-- /Fas 4 skafferinotis -->

<!-- Fas 4 push -->
## Fas 4-granskningen: data och synk

Banan `fas4/fix-data` rättade granskningens fynd i `core/**` och `app/**`. Det som ändrade reglerna:

- **Recept med tillfälligt id.** Allt som namnger ett recept går genom `recipeedit/RecipeIds.kt`:
  id:t följs till server-id:t först (en skärm kan hålla det gamla), och en rad som fortfarande
  namnger ett negativt id listar det i `refs` (`recipe.id` för måltider, `recipe` för listrecept och
  bokposter) och väntar på receptets CREATE. Rader av receptet självt (Klart!, Vill laga, parningar)
  väntar i `OutboxSender` och får server-id:t av `rewriteRecipeCreate`, och går i samma tömning
  (`storedRecipes` växer med svaret). Ett recept utan server-id har ingen visningslogg och hämtas
  aldrig (`DetailFetcher`), så en 404 kan inte radera den enda kopian. Öppna skärmar följer svaret
  (`observeCurrentRecipeId`).
- **En CREATE som servern nekat** är enda kopian av receptet. En ny sparning skriver kroppen i raden
  och lägger tillbaka den i kön med det som föll med den (`requeueRefusedCreate`), status
  `REFUSED_NEW` och kortet erbjuder redigeraren, inte "släpp". `retryFailed` tar nu med beroenden.
- **Bildändringar.** En nyare `RECIPE_IMAGE` ersätter den äldre helt och kopian tas bort. "Släpp min
  ändring" tar bildändringen med sig; en utsläppt redigering som sparas igen köar bildraden om efter
  PATCH:en (en rad väntar på äldre rader av samma recept, så `depends_on` på en nyare rad låser).
- **Konfliktkontrollen.** Basen kommer ur den lagrade JSON:en, aldrig översikten, som en synk flyttar
  medan detaljen står kvar. Enhetens egna skrivningar är ingen konflikt: en server som redan säger
  det redigeringen säger (`sameContent`, svar som tappats) är klar, och efter ett svar flyttas basen
  på köade redigeringar (`rebaseQueuedEdits`, från Vill laga med nyckelordsändringen).
- **Nyckelord** går med serverns namn också på CREATE (`GET /api/keyword/{id}/` för de receptet inte
  har); ett borttaget går på namn, en misslyckad läsning håller raden kvar.
- **`findLostCreate`** (recept och dryck) svarar `Outcome`: en misslyckad sökning ger ingen andra POST.
- **Importkedjan.** Länk, sida och sist text: `RecipeImportSource.AiText` till `ai-import` när
  användaren ber om det, utan leverantör läses bildtexten på enheten. Importtjänsten går genom en
  klient med 120 s (`TandoorApi.importHttpClient`); kvalificeraren för en klient utan
  `AuthInterceptor` är borttagen.
- **Näring.** `Phase4NutritionContractTest` skapar egenskapstyper, livsmedel och fem recept på riktig
  server; `RecipeNutritionFixtureTest` (`:core:sync`) räknar på inspelningarna i `fas4/nutrition/`.
  Ett osänt recepts lagrade JSON behåller `properties` och `food_properties`, aldrig i payloaden.
- **Historiken.** En avbockad post som partnern eller webben rensat arkiveras innan den tas bort.

Referensbilder från Screenshots 42168176542, bara dessa togs: de 13 `shell/fast_push_*` som visar
de ändrade texterna om token och "Ansluter…" och den nya `import/phone_tall_import_page_interpret_light_sv`.

## Push-tjänst (`push-service/`, `:core:sync`, `:feature:shell`, Fas 4)

Efter Fas 4-granskningen: väckningsadressen är ingen hemlighet, så `onMessage` räknar bara ett
meddelande som går att dekryptera (när registreringen har nycklar) och bär registreringens id, och
en väckning läser listan högst var 25:e sekund (`lastSyncWakeMillis` i raden, så det gäller över
processdöd). Samma adress förnyas vid appstart med `{endpoint, id}` utan token (`POST /v1/register`);
tjänsten svarar 401 om den glömt telefonen och appen skickar då token. Token lämnar alltså telefonen
när man slår på och när adressen ändras. Ett förnyande som misslyckas av övergående skäl
(`UNREACHABLE`, `SERVICE_ERROR`, `RATE_LIMITED`) lämnar ACTIVE orört; en ny adress som misslyckas
så behåller den gamla adressen och dess id och prövas igen om 15 minuter (`tandem.push.register`).
Radens läsa-ändra-spara går under en mutex som aldrig hålls över ett anrop, och ett svar som kommer
efter Stäng av eller utloggning avregistreras i stället för att sparas. När distributören släpper
oss får tjänsten veta det, och starten låter den stå tills användaren slår på igen.

Plan §4.3 (A2), B11, #30; "Klart när": en vara som partnern lägger till kommer fram som notis inom
1 minut utan att appen är öppen. **Valfritt:** utan tjänsten fungerar allt som förut
(bakgrundssynken och listnotisen). Drift och API för den som kör tjänsten: [PUSH.md](PUSH.md).

**Beslut (design):**

- **Ett hushåll per tjänst.** Operatören ger tjänsten en egen Tandoor-token (`TANDOOR_TOKEN` eller
  `TANDOOR_TOKEN_FILE`, läsrätt räcker) för en användare i hushållet. Vid start frågar tjänsten
  `GET /api/user-space/all_personal/` vilket space och hushåll token hör till (det aktiva
  medlemskapet; FACTS "d") och nyckeln blir `s<space>-h<hushåll>` (`h0` utan hushåll). Fler hushåll
  = fler containrar. Inköpslistan är hushållets (FACTS "Fas 2 b"), så en token räcker.
- **Polling, bara antal.** Var `POLL_SECONDS` (30–600, standard 45): `GET
  /api/shopping-list-entry/?page_size=1` (antalet, `count`, och serverns `timestamp`) och `GET
  ...?page_size=1&updated_after=<förra timestamp>` (URL-kodad, `>=`). Ändrat = delta > 0 **eller**
  ett annat antal (radering syns inte med `updated_after`). Första läsningen är baslinjen. Ingen
  polling alls när ingen telefon är registrerad. Själva posterna läses aldrig.
- **Väckning utan innehåll.** `POST` till varje registrerad UnifiedPush-adress med
  `{"tandem":"sync","id":"<registreringens id>"}`, `TTL: 300`, `Urgency: high`; krypterad enligt
  RFC 8291 (`aes128gcm`, standardbibliotekets ECDH/HKDF/AES-GCM) när appen skickat sina Web
  Push-nycklar (connectorn ger alltid nycklar), annars i klartext (den säger ändå bara "synka").
  404/410 från distributören tar bort registreringen.
- **Registrering med appens token, som glöms.** `POST /v1/register` med `Authorization: Bearer
  <appens Tandoor-token>` och `{endpoint, p256dh, auth}`. Tjänsten frågar Tandoor en gång
  (`all_personal`) och jämför space/hushåll; gäster (`guest`-gruppen) och andra hushåll nekas
  (403). Token sparas aldrig och loggas aldrig. Svaret är ett slumpat **id** (16 byte hex) som
  appen sparar: avregistrering (`/v1/unregister`) och testnotis (`/v1/test`) räcker med
  adress + id, så en utloggad telefon kan också avregistrera sig. Alternativet med en hemlighet per
  hushåll valdes bort: den måste delas ut och roteras, medan Tandoors token redan finns i appen.
- **Sparat:** per telefon adressen, dess publika nycklar, id, hushållets nyckel och "senast sedd"
  (`DATA_DIR/registrations.json`, `0600`, skrivs atomärt). Inget annat. Registreringar som inte
  förnyats på `REGISTRATION_TTL_DAYS` (60) eller hör till ett annat hushåll (token byttes) rensas.
- **Gränser:** brytare/backoff i pollningen (intervall × 2^fel, högst 15 min; minst `Retry-After`
  vid 429/503; 15 min direkt vid avvisad token), högst 60 Tandoor-kontroller/min, testnotis högst
  var 10:e s per telefon, `MAX_ENDPOINTS` (20). Token bucket på API:t (20/min, skur 10) i två slag:
  en begäran som bevisar en registrering (adress och id) har en egen hink per registrering, så en
  flod från en främling aldrig når telefoner som redan är registrerade; övriga som kommer så långt
  att Tandoor ska frågas har en hink per klient-IP. Den som varken har id eller token nekas utan att
  röra en hink. Bakom en proxy är klient-IP proxyns tills `TRUSTED_PROXIES` (CIDR, av som standard)
  är satt; då går `forwardedClient` från höger i `X-Forwarded-For` till första adress som inte är
  en betrodd proxy, och från en obetrodd avsändare ignoreras huvudet helt. Hinken för Tandoor är en
  enda med flit: den skyddar Tandoor.
- **Adresser:** `https://`, utan användarinfo, och utan `ALLOW_HTTP_ENDPOINTS=true` (bara test/LAN)
  aldrig den egna maskinen: `validEndpoint` nekar `localhost`, loopback, link-local och oangivna
  adresser i klartext, och dialerns `Control` samma sak på den uppslagna adressen. Privata adresser
  är tillåtna med flit (ett hushålls ntfy på LAN; https kräver ändå ett giltigt certifikat).
  **Ingen klient följer omdirigeringar** (`noRedirects`): en väckning ska aldrig skickas vidare, och
  en Tandoor-token får inte följa med till en annan adress, så `TANDOOR_URL` är den slutliga
  adressen. En 3xx blir `StatusError`, och registreringen ligger kvar.
- **`/healthz`** har ingen inloggning och är nåbar genom proxyn, så den säger bara `{healthy}`.
- **Loggar:** JSON (`log/slog`), aldrig token, aldrig listinnehåll, bara värdnamnet för
  väckningsadresser (sökvägen är distributörens hemliga ämne).

**Tjänsten** (`push-service/`, Go 1.27 med bara standardbiblioteket): `config.go` (miljövariabler,
inga standardvärden som pekar på en server), `tandoor.go` (de två GET-anropen, 401/403 → avvisad,
429 → `Retry-After`), `poller.go` (`Backoff`, `Poller.PollOnce`/`WakeAll`), `pusher.go`,
`webpush.go` (RFC 8291), `store.go`, `api.go` (`/healthz`, `/v1/info`, `/v1/register`,
`/v1/unregister`, `/v1/test`, `RateLimiter`), `main.go` (`-healthcheck` för containerns
HEALTHCHECK). Dockerfile: `golang:1.27.2-alpine` (digest, alltid på byggarens egen plattform,
korskompilerar med `TARGETOS`/`TARGETARCH`) → `scratch`, statisk binär, användare 65532, volym
`/data`. **CI** (`push-service.yml`, bara vid ändringar i `push-service/**`, Go-versionen läses ur
Dockerfile så att tester och image alltid har samma): gofmt, `go vet`, `go test -race` (falska
Tandoor- och distributörsservrar, RFC 5869-testvektorn och RFC 8291 bilaga A: `sealWebPush` ger
exakt RFC:ns meddelande, och `WebPushVectorTest` i `:core:sync` dekrypterar samma meddelande med
connectorns `WebPushHybridDecrypt`, så webpush.go och telefonens kod är bundna till varandra genom
RFC:n; röktestets `FakePushService` är en egen Kotlin-kopia och bevisar connectorn och Tink under
R8, inte webpush.go), imagen byggs (pushas aldrig från en gren), jobbet `platforms` bygger båda
plattformarna med samma flaggor som publiceringen till en fil och kontrollerar index och binärer,
integrationstest per Tandoor-version (2.6.13, 2.7.1): tillfällig Tandoor, hushåll med operatör,
telefon och partner plus en utomstående, tjänsten startas från den byggda imagen, telefonen
registrerar en falsk UnifiedPush-adress med Web Push-nycklar, utomstående nekas, testnotisen kommer,
partnern lägger till en vara via API:t och väckningen måste komma inom 60 s (8–15 s i första
körningen) och dekrypteras till exakt `{"tandem":"sync","id":…}`. Steget skriver imagens storlek och
minnet (ca 3 MB) i sammanfattningen.
**Publicering:** jobbet `publish` körs bara för en `v*`-tagg (`ghcr.io/<ägare>/tandem-push:<version>`,
linux/amd64 och linux/arm64); ägaren bestämmer när. Det stoppar som `release.yml` om taggen inte är
`v<versionName>` eller inte finns på `main`, flyttar `latest` bara för den högsta taggen (taggar
sätts här ibland i efterhand) och varnar till sist om imagen inte går att hämta utan inloggning: ett
nytt paket är privat tills ägaren ändrat det ([RELEASE.md](RELEASE.md) avsnitt 2). Bygget i `publish`
är ett nytt bygge, inte imagen som testades (`VERSION` skiljer med flit, och `apk add ca-certificates`
är inte låst). `pr.yml` ignorerar `push-service/**` och röktestet hoppar över dem.

**Appen:**

- **Bibliotek:** `org.unifiedpush.android:connector` 3.3.5 (Maven Central, Apache-2.0, släppt
  2026-08-22, SHA-1 för aar/sources kontrollerade mot Maven Central). Den drar in JVM-`tink`, som
  är utbytt mot appens `tink-android` (samma klasser) i `core/sync/build.gradle.kts`. Ingen Google-
  tjänst, så både `sideload` och `play` har funktionen.
- **`:core:model`** `push/FastPush.kt`: `FastPushState`, `FastPushStatus` (OFF, REGISTERING,
  ACTIVE, FAILED), `FastPushAvailability` (AVAILABLE, DEMO, GUEST, NO_ACCOUNT), `FastPushError`,
  `PushDistributor`, `FastPushResult`. **`:core:data`** `push/FastPushRepository`.
- **`:core:sync`** `push/`: `DefaultFastPushRepository` (implementerar även `FastPushReceiver`),
  sparat per konto i `sync_state` (`entity = "fast_push"`, JSON i `hash`, ingen schemaändring,
  försvinner med kontot), `PushServiceClient` (appens delade klient: bara https, appens
  User-Agent och gränser), `UnifiedPushGateway`/`PushDistributorGateway` (instans = kontots id),
  `TandemPushService` (connectorns `PushService`, inte exporterad, i `core:sync`s manifest),
  `WorkManagerPushWakeScheduler` → `work/PushSyncWorker` (`tandem.sync.push`, expedierad, KEEP) →
  `PushWakeUp` (hel läsning av listan med `ShoppingSync.refresh(full = true)`, sedan 4 s så att
  `ShoppingChangeNotifications` hinner posta sin samlade notis), `AndroidFastPushNotifier`
  (testnotisen i kanalen `shopping`, id 1251, utan att röra `TandemNotificationIds`).
  `SyncStarter.start()` anropar `DefaultFastPushRepository.start()`: aktivt konto med push på →
  `UnifiedPush.register` igen (distributören skickar adressen igen → tjänsten får "senast sedd"),
  byte/utloggning/demoläge → avregistrering hos distributören **och** hos tjänsten (`Held`, i
  minnet eftersom kontots rader kan vara borta; ett ntfy-ämne utan lyssnare svarar ändå 200, så
  tjänsten hade annars väckt det i 60 dagar). Meddelanden till en annan instans eller när push är
  av → avregistrering hos distributören.
- **`:feature:shell`** `push/`: `FastPushScreen(state, onAction, …)` + `FastPushViewModel`,
  `FastPushPage`/`RouteFastPushPage` (som `AccountsPage`), nyckeln `FastPushSettingsKey`
  (en "Mer-sida", detaljpanel på surfplattan), raden "Snabb push (egen tjänst, experimentell)" på
  Synk-sidan (`SettingsPages.Sync` har fått `onOpenFastPush`). "Slå på" slår också på "Notis när
  någon ändrar listan" (det är den notisen väckningen leder till) och frågar efter
  notisbehörigheten i sammanhanget. Utan distributör: vad man ska installera och "Leta igen"
  (läses också om när skärmen kommer tillbaka). Bara `https://` (appen tillåter ingen klartext,
  plan 5.5).

**Tester:** `FastPushRepositoryTest` (`:core:sync`, HTTPS-MockWebServer som tjänsten och en falsk
distributör), `FastPushViewModelTest`, `FastPushScreenTest`, `FastPushScreenshotTest` och
`FastPushAccessibilityTest` (`:feature:shell`). Referensbilder `shell/fast_push_*.png`; Synk-sidans
bilder har spelats in igen för den nya raden.
<!-- /Fas 4 push -->

<!-- Fas 3 läge -->
## Fas 3 – läge (uppföljning av delstegen)

Fas 3 byggs i delsteg på grenen `claude/vigilant-galileo-1xv20t`. Det här avsnittet uppdateras
**efter varje commit** så att arbetet kan tas upp igen där det avbröts: vad som är klart, vad som
pågår och vad nästa steg är. Varje delsteg har sitt eget avsnitt i BYGGE (kontraktet och
banan), CHANGELOG `[Unreleased]` och ROADMAP "Fas 3".

| Delsteg | Läge | Avsnitt |
|---|---|---|
| Receptredigeraren (#22) | ✅ klart 2026-11-03, CI grön (PR, Contract 2.6.13/2.7.1, röktest, referensbilder) | "Fas 3 – kontrakt", "Receptredigeraren" |
| Import (dela länk/text, foto och PDF via Tandoors AI-import) | ✅ klart 2026-11-03 (commit 318216f), CI grön | "Importera recept" |
| Widgets, snabbinställningsruta och genvägar | ✅ klart 2026-11-03 (commit 318216f), CI grön | "Widgets, snabbinställning och genvägar" |
| Dra och släpp i matsedeln, näringsvärden | ✅ klart 2026-11-03 (commit 318216f), CI grön | "Dra och släpp i matsedeln och näringsvärden" |

### Alla delsteg klara 2026-11-03

Grenen `claude/vigilant-galileo-1xv20t` (PR Demacish/tandem#4) bär hela Fas 3; PR-, Contract-
(2.6.13 och 2.7.1), röktest- och Screenshots-körningarna är gröna på `318216f`. Referensbilderna
för importen (`feature/recipes/src/test/screenshots/import/`) och de tre receptvybilder som
näringsvärdena ändrar är incheckade. Återstående punkter står under "Kvar till senare" i varje
avsnitt; ROADMAP "Fas 3" är avprickad. Observerat på CI-runnern men inte incheckat: små
pixelavvikelser i åtta skafferibilder och en bokbild (inom toleransen, PR-körningen är grön).
<!-- /Fas 3 läge -->

<!-- Fas S hemma-data -->
## Skafferiet – data och synk (`:core:sync`, `:core:network`, Fas S)

Hemma-data-banans del av Fas S (#23, #26, #28, #46 och datadelen av #27/#44; plan §8.8). Allt
ligger i `core/sync/.../pantry/` och `.../scan/` och binds i `di/PantryModule.kt`, som ersätter
appens `TemporaryFasSPantryModule` och `TemporaryFasSScanModule` (borttagna):

| Gränssnitt (`:core:data`) | Implementation |
|---|---|
| `PantryRepository` | `OfflineFirstPantryRepository` |
| `StaplesRepository` | `DefaultStaplesRepository` |
| `MakeNowRepository` | `DefaultMakeNowRepository` |
| `FoodAliasRepository` | `OfflineFirstFoodAliasRepository` (+ `FoodAliasReader`) |
| `BarcodeLookup` | `DefaultBarcodeLookup` (+ `core:network` `OpenFoodFactsClient`) |

Uppgiftsfördelningen ändrades av arbetsflödet: `FoodAliasRepository`, `BarcodeLookup` och
Open Food Facts-klienten byggdes här (tabellen "Vem bygger vad" ovan nämner skanningsbanan);
skanningsbanan använder dem.

**Nätverk:** `TandoorApi.inventory` (`InventoryService`: platser, poster med `empty` bara för
existenskontrollen, loggen), `TandoorApi.automations` (`AutomationService`, typ `FOOD_ALIAS`) och
`TandoorApi.pantryFoods` (`PantryFoodService`: `PUT food/batch_update/` som svarar `{}`, `POST
food/` för en basvara som spacet saknar). `RecipeListQuery.makeNow` är nu ett **heltal**. DTO:er
i `dto/PantryDtos.kt`, rader i `used-endpoints.txt` och `DtoFixturesTest` (båda versionernas
`fas-s/`; banans `notModelled`-rader är borttagna). **Open Food Facts** (`openfoodfacts/`,
`di/OpenFoodFactsModule`): en helt egen OkHttp-klient (ingen `TandoorHttpClient`, ingen
interceptor, token eller kaka från Tandoor), HTTPS, en förfrågan åt gången och högst en per
sekund, 5/10/15 s tidsgränser, User-Agent `Tandem/<versionName> (+https://github.com/Demacish/tandem)`;
bara koden går ut (i sökvägen) plus den fasta fältlistan `fields=code,product_name,...`. 404 eller
`status: 0` = `NotFound`, 429 = `Throttled`. Två publika svar ligger som testresurser.

**Offline först:** varje ändring skrivs i `inventory_location`/`inventory_entry`/`food_alias` och
köas med `OutboxDao.enqueue` i **en** transaktion (`PantryDao.inTransaction`). Payloader i
`PantryPayloads`: plats `{name, is_freezer}` (avsändaren lägger till `household: {id, name}` ur
raden eller kontot), post `{inventory_location: <id>, food: {name[,id]}, unit: {name}, amount,
expires, note: "", sub_location}` (refs + `depends_on` när platsen är ny; avsändaren byter id:t
mot **hela** platsen med `is_freezer` och hushållet, `PantryLocations`), PATCH bara ändrade fält,
"Slut" = `{amount: 0}`, "−1", DELETE. Utan enhet skickas standardenheten (`sync_pantry_default_unit`,
"st"/"pcs"). Skapad + ändrad + "Slut" offline = **en** CREATE med mängd 0; skapad + raderad = inget.
En plats som raderas tar sina poster med sig (lokalt, och deras köade ändringar; servern kaskadar).
Platsernas ordning (`reorderLocations`) finns bara på enheten (`location_order`).

**Hushållet:** listorna är space-breda (FACTS "Fas S b"). Allt lagras; `observeLocations`,
`observePantry`, `observeExpiring` och `observeAvailableFoodIds` visar bara platser med kontots
`server_account.household_id` (plus de som skapats på enheten). Ett riktigt konto vars hushåll är
okänt (inte läst än, eller medlem utan hushåll) ser bara enhetens egna platser, aldrig andras; bara
demoläget visar alla (Fas S-granskningen, fix-data). Varje ändring av en plats eller post (döp om,
radera, "Slut", "−1", flytta, ny post, Packa upp) prövar samma regel först. En plats kan inte skapas
medan hushållet är okänt (`tandem.pantry.household-unknown`).

**Standardplatserna** Kyl, Frys (`is_freezer`) och Skafferi (enhetens språk, `strings_pantry.xml`)
skapas av `PantryRepository.refresh()` när hushållets lager är tomt efter en komplett läsning, en
gång per hushåll och enhet (`sync_state` `pantry_default_locations`). **Hemma-skärmen ska anropa
`refresh()` när den öppnas** (det är "första användningen"); raderar man alla platser senare kommer
de inte tillbaka. Deras CREATE är märkt (`tandem_default`, skickas aldrig): avsändaren letar redan
vid första försöket efter en plats med samma namn i hushållet som ingen CREATE på enheten tagit och
tar den äldsta, så två telefoner som öppnar Hemma samtidigt får en Kyl, en Frys och ett Skafferi.

**Läsningar** (`PantryReader`, låset delas med avsändarna): alla platser och poster med mängd > 0
(utan `empty`, så "Slut"-poster lämnar enheten), komplett eller inget. Rader med köad PATCH behåller
sitt lokala läge, köad DELETE hålls borta, platsernas ordning står kvar. Aldrig för gäster (403).
`SyncEngine` kör `PantrySyncStep` efter böckerna: lagret högst var 5:e minut (alltid med de små
tabellerna eller vid start/inloggning/pull to refresh), aliasen med de små tabellerna (och en gång
om de aldrig lästs), och basvaror som väntar på ett livsmedel. `FakeTandoorServer` svarar tomma
sidor på listorna, så motorns andra tester inte får 404.

**Avsändare** (`PantryOutboxHandlers.kt`, `FoodAliasOutboxHandler.kt`): `inventory_location`
(CREATE med hushållet; ett omförsök efter ett förlorat svar tar en plats med samma namn i hushållet
som ingen annan CREATE på enheten tagit), `inventory_entry` (CREATE med hela platsen och samma
omförsöksregel som inköpslistan; PATCH/DELETE kontrolleras först mot en komplett läsning med
`empty=true`, högst en per minut, så en post som en annan telefon raderat släpps **utan** 404) och
`food_alias`. Fas S-granskningen (fix-data):
- Den nästlade platsen i en ny post eller en flytt byggs av **serverns** plats (en komplett
  läsning av platserna, högst en minut gammal och läst om efter varje egen platsändring), inte av
  Room: annars döpte en gammal kopia om partnerns plats tillbaka (FACTS "Fas S b": objektet
  skrivs). Room tar serverns namn och `is_freezer`. Bara en egen namnändring som fortfarande väntar
  skickar de lokala värdena. En plats som inte finns längre: posten släpps med sina köade
  ändringar (`DroppedChanges.NOT_FOUND`) i stället för att bli FAILED eller skapa platsen igen.
- "−1" köas som en **ändring** (`tandem_relative`, `base_snapshot` = mängden före): avsändaren
  läser postens mängd nu och skickar `max(0, server + (ny − före))`, så två telefoner som tar en
  var från 3 lämnar 1. "Slut", redigeraren och Ångra skickar värdet som det är.
- En rad som väntar på en CREATE som köats **efter** den (en post flyttad offline till en plats
  skapad senare) väntar på den (`depends_on`) och tömningen fortsätter, i stället för att hela
  kontots outbox fastnar; vid en sammanslagning ärver raden det nyare av de två beroendena. `BATCH_ON_HAND` går genom inköpsbanans `FoodOutboxHandler` (en rad) till
`FoodOnHandBatchSender`: alla redo rader med samma batchnyckel i **ett** `PUT food/batch_update/`.
`ShoppingTables.reapplyQueuedFoods` lägger på köade `on_hand` igen efter omläsningen av livsmedlen.
Varje skickad skafferirad meddelar `PantryChanges` (Kan laga nu läses om).

**Packa upp** (`observeUnpackable(today)`/`unpack`): dagens inköpsposter som bockats av **på den här
telefonen** (`sync_state` `pantry_checked_here`, skrivs av `setChecked`; Fas S-granskningen,
fix-data: partnerns inköp erbjuds inte på båda telefonerna) och fortfarande är avbockade med
`completed_at` på enhetens kalenderdag, utom de som packats upp eller hoppats över i dag (`sync_state`
`pantry_unpacked`, `yyyy-MM-dd|id,...`; nästa dag börjar listan om). Båda mängderna följer en posts
tillfälliga id till dess server-id (`id_mapping`), så en vara som packats upp före sändningen inte
erbjuds igen. Mängd 0 blir 1.

**Basvaror** (`DefaultStaplesRepository`, `core:domain` `StapleCatalog`): en kurerad lista (salt,
svartpeppar, vitpeppar, olivolja, rapsolja, vatten, socker, vetemjöl, smör, ättika, soja, bakpulver,
bikarbonat, vaniljsocker, kanel, buljongtärning, honung) med svenska och engelska namn. Ett namn
hittar spacets livsmedel med samma namn (eller plural), annars med ett annat namn för samma basvara
("Black pepper" → "svartpeppar"). Att lägga till markerar *har hemma* med `BATCH_ON_HAND` (av och på
igen före sändning tar ut varandra). En basvara som spacet saknar skapas med `POST food/` när
enheten är online, annars vid nästa synk (`resolvePending`). Medan en basvara väntar på sitt
livsmedel minns telefonen användarens senaste val (`sync_state` `pantry_staples_unmarked`, en
JSON-lista med namnnycklarna som bockats av; komplettering-2): den visas med det valet, och
`resolvePending` markerar livsmedlet bara om basvaran fortfarande ska vara hemma. `markSuggestionsShown` är en
enhetsinställning (`sync_state` `pantry_staples_suggested`). UI:t kan visa
`StapleCatalog.suggestions` (`displayName("sv"|"en")`) eller egna strängar.

**Kan laga nu** (`DefaultMakeNowRepository`):
- tre anrop `recipe?makenow=0|1|2&page_size=100` (högst 5 sidor var), grupperna med
  `core:domain` `MakeNowGroups` (minsta N vinner), lagrade i `make_now`; offline visas det
  lagrade med `stale`. Recept som saknas lokalt får en översiktsrad ur svaret.
- **När:** när `observe` börjar samlas, efter varje `PantryChanges` och via `refresh()`, högst en
  gång i minuten om inte `force`.
- **Filtren** används på enheten (nyckelord med barn i ett led, maxtid där 0 = okänd tid tas med);
  Tandoors receptsök har inget måltidsfilter, så `MakeNowFilter.mealTypeId` används inte.
- **Bort:** drycker enligt `DrinkIndex` (samma regel som Drycker: en dryckesrot som `Dryck`,
  `Drycker` eller `Beverages`, eller ett barn till en, `DrinkIndex.isDrinkKeyword`) och nedladdade
  recept utan livsmedel (de ligger alltid i `makenow=0`). Ett Har allt-recept utan lagrad detalj
  hämtas i bakgrunden (högst 20 per runda), så ett recept utan livsmedel försvinner.
- **Saknade varor** räknas live med `MissingIngredients` för recept med nedladdad detalj (`food`
  med `substitute_*`/`ignore_shopping`/`recipe_id`, *har hemma* och hushållets lager > 0). För ett
  recept utan detalj hämtar `missingFoods(id)` detaljen genom `DetailFetcher`s bakgrundskö, högst
  20 samtidigt (annars `Throttled`), och sparar listan i `make_now.missing_foods`.
- **Ordning:** "Använd upp" först (`UseUpRanking`, inom 3 dagar), annars namnordning som serverns.
  Vilka recept som använder något som går ut snart frågas också servern: ett
  `recipe?makenow=2&foods_or=<livsmedel>` per livsmedel (de fyra som går ut först), sparat per konto
  i `sync_state` `make_now_use_up`, så ett recept lyfts även utan nedladdad detalj.
  "Överraska mig" (`surprise`) väljer slumpvis bland gruppens recept med samma filter (fungerar
  offline och i demoläget; inget extra `random=true`-anrop).
- `FoodDto.toEntity` fyller nu `substitute_on_hand`, `substitute_ids` och `recipe_id`.

**Inlärda alias** (`OfflineFirstFoodAliasRepository`, `FoodAliasReader`): alla `FOOD_ALIAS` läses
in i `food_alias`; `find` matchar utan versaler (nyckeln = trimmad, gemen, högst 128 tecken).
`learn` gör aldrig en dubblett: samma text (utan versaler) pekas om (PATCH `param_2`) eller lämnas
när den redan pekar på livsmedlet; ett alias från webben (typ OTHER) vinner och ändras inte.
Avsändaren kontrollerar spacets alias (en komplett läsning, högst en minut gammal) före en CREATE
och tar över samma `param_1` från en annan telefon i stället för att skapa en till; ett alias från
webben pekas aldrig om, enhetens rad tar serverns livsmedel. `name` =
"Tandem: streckkod"/"Tandem: kvitto" (OTHER = "Tandem"). Gäster: `READ_ONLY`, och listan läses inte.

**Streckkod** (`DefaultBarcodeLookup`): giltig EAN-8/UPC-A/UPC-E/EAN-13 (GS1-kontrollsiffra) annars
fel utan anrop. En UPC-E (8 siffror, kontrollsiffran är den utvidgade UPC-A:ns) slås upp och cachas
som sin UPC-A (`Gtin.expandUpcE`), aliaset ligger kvar på koden som den skannades. Sedan inlärt
alias (livsmedlets namn, inget anrop; online läses spacets alias om först när den senaste
**lagrade** läsningen är äldre än 5 s, så en kod som telefon A just kopplat känns igen direkt på
telefon B, också strax efter en synk), cachen `barcode_product` (hittad
30 dagar, "finns inte" 7 dagar), sist Open Food Facts. Produktnamnet på enhetens språk
(`product_name_sv`/`_en`) när det finns. Offline används en gammal cache hellre än inget.
Demoläget frågar aldrig Open Food Facts.

**Demo** (`demo/DemoPantry.kt`, från `DemoSeeder`): Kyl, Frys och Skafferi med demorecepternas
livsmedel (vispgrädde och lax går ut i morgon), basvarorna *har hemma*; en gång per
innehållsversion och språk, utgångsdatumen flyttas med dagarna. Kan laga nu räknas på enheten ur
demorecepten (Har allt: lax, pannkakor; Saknar 1: havregrynsgröt; Saknar 2: tomatsoppa).

**Tester:** `PantrySyncTest`, `MakeNowSyncTest`, `StaplesSyncTest`, `ScanDataSyncTest`
(Robolectric, `FakePantryTandoor` i de inspelade `fas-s/`-formerna för **2.6.13 och 2.7.1**):
offline skapa/ändra/"Slut"/radera med få anrop, flytt till en ny plats, hushållsfiltret,
standardplatserna, poster raderade någon annanstans utan 404, Packa upp, gäst, konton och demo;
Kan laga nu = de inspelade makenow-svaren (drycken bort) och de lokalt räknade saknade varorna
stämmer med varje grupp, Använd upp, en gång i minuten, Överraska mig, detalj vid behov, demo;
basvaror i en batch, av/på som tar ut varandra, okänd basvara; alias utan dubbletter (också från
en annan telefon), 128 tecken, gäst; streckkod med alias, cache, "finns inte", offline och demo.
`PantryServicesTest`, `OpenFoodFactsClientTest` (`:core:network`), `MakeNowGroupsTest`,
`StapleCatalogTest` (`:core:domain`).
<!-- /Fas S hemma-data -->
<!-- Fas S hemma-ui -->
## Hemma, Kan laga nu och Packa upp (`:feature:pantry`, Fas S, hemma-ui)

Skärmarna för skafferiet (plan §8.8, #23, #26, #28, #46) mot `core:data`-kontrakten i "Fas S –
kontrakt"; data och synk kommer från hemma-data-banan ("Skafferiet – data och synk" ovan,
`PantryModule` i `core:sync`). Hemma anropar `PantryRepository.refresh()` när sidan öppnas (tyst;
offline visas noticen), så Kyl, Frys och Skafferi skapas första gången. Alla sidor följer Handla:
tillståndslös `XScreen(state, onAction)`, `@HiltViewModel` med `StateFlow` och engångseffekter,
`SavedStateHandle` för det som ska överleva rotation och processdöd.

| Sida (nyckel) | Fil | Innehåll |
|---|---|---|
| Hemma (`PantryKey`), en plats (`PantryLocationKey`) | `hemma/PantryViewModel.kt`, `PantryScreen.kt`, `PantryRows.kt`, `PantryDialogs.kt` | platserna som kort (två kolumner från 600 dp, tre från 1100 dp, båda orienteringarna), raderna med mängd och bäst före i färg, "−1" och "Slut", Flytta (dialog), Ändra (tryck), "Har hemma" (`observeOnHandFoods` + basvarorna), Packa upp-kortet, Kan laga nu-knappen ("2 varor går ut snart"), skannrarna (foto av kylen bara med AI-nyckel och inte i demoläget), en ny Tandoor utan platser ("Lägg till Kyl, Frys och Skafferi" i appens språk), tomt läge med alla sätt att fylla skafferiet, gäst, offline med antal väntande |
| Post (`PantryEntryKey`, helskärm) | `entry/PantryEntryViewModel.kt`, `PantryEntryScreen.kt` | livsmedel med förslag ur `RecipeRepository.observeFoods`, mängd (decimalkomma), enhet med snabbval ur skafferiet, plats, bäst före med snabbvalen `ExpiryChoice.forLocation` (frysen längre) och kalendern, anteckning; "Spara"/"Ta bort varan" fasta ovanför tangentbordet |
| Packa upp (`UnpackKey`) | `unpack/UnpackViewModel.kt`, `UnpackScreen.kt` | dagens avbockade varor (`observeUnpackable`), plats och dag för alla eller per vara, kryssa ur för att hoppa över en, "Lägg in n varor" och "Hoppa över" fasta nedtill |
| Basvaror (`StaplesKey`) | `staples/StaplesViewModel.kt`, `StaplesScreen.kt` | förslagen (`R.array.pantry_staple_suggestions`, översatta) och hushållets basvaror som checklista, egna, ta bort (Ångra); "Spara" skickar `addStaples` och `setOnHand` i batch och `markSuggestionsShown`, "Inte nu" räknas också som visad |
| Kan laga nu (`MakeNowKey(useUpFirst)`) | `makenow/MakeNowViewModel.kt`, `MakeNowScreen.kt`, `MakeNowRows.kt` | flikar Har allt / Saknar 1 / Saknar 2 på telefon (och telefon liggande), grupperna sida vid sida på surfplatta (Har allt bredvid Saknar 1 + 2, tre kolumner från 1000 dp); drycker (`Dryck`) sorteras bort, recept som använder något som går ut inom 3 dagar först och märkta; de saknade varorna hämtas när raden visas (`missingFoods`, en åt gången), filter måltidstyp/nyckelord/tid (Tandoor har inget måltidstypsfilter: en måltidstyp erbjuds när spacet har ett nyckelord med samma namn, t.ex. "Middag", och filtrerar på enheten på det nyckelordet och dess barn; Överraska mig väljer då bland raderna som visas), Överraska mig, "Laga" (kokläget) och "Lägg det som saknas på listan"; basvarukortet första gången; `useUpFirst` öppnar första gruppen med ett sådant recept |

**Routen** `PantryRoute(key, onNavigate, onOpenRecipe, onBack, onStartCooking, onOpenScanner,
missingToList)`: `onOpenScanner(PantryScanner, locationId?)` (skalet öppnar `BarcodeScanKey`,
`ReceiptScanKey` eller `FridgeScanKey`), `onStartCooking` (`CookKey`), och platsen
`MissingToListSheet = @Composable (recipeId, missingFoodIds, request, snackbarHostState) -> Unit`
som skalet fyller med feature:shoppings `RecipeMissingShoppingSheet`.

**Gemensamt utanför modulen** (små tillägg i delade moduler):

- `core:data` `time/CalendarDays` (`today()`, `observeToday()`), bunden av `CalendarModule` till
  `SystemCalendarDays`: enhetens dag (bäst före räknas i telefonens tidszon, inte serverns), ny
  dag strax efter midnatt och minst var 15:e minut (tidszon eller klocka ändrad). Tester:
  `SystemCalendarDaysTest`; `core:testing` `time/FakeCalendarDays`.
- `core:data` `PantryRepository.observeOnHandFoods()` (standard tom): *har hemma* utan lagerpost
  i hushållets platser. `core:sync` `OfflineFirstPantryRepository` implementerar den ur `food`
  (`on_hand`) och `inventory_entry` (test i `PantrySyncTest`); `FakePantryRepository.onHandFoods`.
- `core:ui` `pantry/PantryText.kt`: `ExpiryUrgency` (NONE/LATER/SOON/TODAY/EXPIRED, `isUrgent`),
  `expiryText` ("går ut i morgon", "gick ut i går", "går ut om 5 dagar", "bäst före 4 nov."),
  `formatDay`, `formatPantryAmount` (decimalkomma), `foodTitle`, `ExpiryLabel` (färg + ikon +
  text, radbryts); strängarna i `strings_pantry.xml`. Delas med Idag och kokläget.
- `feature:shopping`: `RecipeShoppingAction.Open(servings, missingFoodIds)` kryssar exakt de
  saknade livsmedlen (resten under "Finns hemma", `RecipeShoppingUiState.fromPantry` byter
  hjälptexten), `RecipeShoppingRow.foodId`, `RecipeMissingShoppingSheet` (öppnar sig själv för
  varje ny `request`, inte igen efter en rotation; ett recept som inte finns i telefonen ger ett
  meddelande), `UnpackPromptRoute`/`UnpackPromptViewModel` och `ShoppingRoute(onOpenUnpack)`,
  `ShoppingScreen(unpackPrompt)` (kortet bland noticerna, inget för en gäst).
- `feature:home`: `TodayPantryViewModel` (Har allt först, sedan Saknar 1, utan drycker; Går ut
  snart med antal recept), `TodayRoute(onOpenMakeNow)` (null = inga rader och ingen ViewModel, som
  i `TodayRouteTest`), `TodayScreen(pantry, onOpenMakeNow)`; raderna står efter planen och döljs
  när de är tomma.
- `feature:cook`: `pantry/CookPantry.kt` ("Tog något slut?": receptets livsmedel som finns i
  skafferiet, hopfällt, "−1" och "Slut" med Ångra, aldrig automatiskt), `CookScreen(pantryActions)`
  → `CookDonePage` ovanför "Spara i kokloggen"; dolt för gäster och utan träffar.
- `feature:shell`: Mer → Hemma först (före böckerna), `ShellFeatures.Today(onOpenMakeNow)`,
  `Shopping(onOpenUnpack)`, `Pantry(onOpenShoppingList)`; Idag → `MakeNowKey(useUpFirst)`, Handla
  → `UnpackKey`, "Visa listan" → Handla-fliken.

**Tillgänglighet:** en lagerrad är **en** nod ("Grädde, 3 dl, Kyl, går ut i morgon[, väntar på att
skickas]") med TalkBack-åtgärderna Slut, En mindre och Flytta, och trycket Ändra; knapparna på
raden är för touch. "Har hemma"-rader och raderna i "Tog något slut?" likadant. Bäst före visas med
färg, ikon och text. Ikonerna (kitchen, barcode_scanner, receipt_long, photo_camera, swap_horiz,
edit, event, casino, inventory_2) ligger i modulens egna `drawable/pantry_ic_*` (Material Symbols
Rounded på NOTICE-commiten, blob-hashar kontrollerade), så parallella banor inte lägger till samma
namn i `TandemIcons`.

**Medvetna val:** att ta bort en post eller en plats frågar först (sidan stängs, eller Tandoor tar
platsens poster med sig), allt annat som försvinner har Ångra; Tandoors post byter aldrig livsmedel
eller enhet, så ett nytt livsmedel eller en ny enhet ersätter posten (ny post, gamla bort);
basvarorna erbjuds som ett kort överst i Kan laga nu i stället för att öppnas av sig själva;
dialogerna har `surfaceContainerLow` som Veckans (temats `surfaceContainerHigh` ger textknapparna
bara 4,2:1 i ATF).

**Tester:** `PantryViewModelTest` (gruppering, färger över midnatt, Ångra, Har hemma, platser,
gäst, offline, foto av kylen), `PantryEntryViewModelTest`, `UnpackViewModelTest`,
`StaplesViewModelTest`, `MakeNowViewModelTest` (bland annat exakt de saknade till listan),
`PantryScreensTest` (Compose), `PantryScreenshotTest` och `PantryAccessibilityTest` (`PantryShot`:
telefon stående och liggande, surfplatta i båda orienteringarna, mörkt, teckenstorlek 2, svenska och
engelska), `TodayPantryViewModelTest`, `CookPantryTest`, `RecipeShoppingViewModelTest`
(`fromCookNowOnlyTheMissingFoodsAreTicked`), `PantryTextTest` (`core:ui`).
<!-- /Fas S hemma-ui -->
<!-- Fas S drycker -->
## Drycker och "Passar med" (`:feature:recipes`, `:core:sync`, Fas S, drycker)

Drycker kopplade till rätter (#43, B20, plan §8.8) mot `DrinkRepository` i "Fas S – kontrakt".

**Modellen på servern** (alla namn är serverdata och syns på webben):

- En **dryck** är ett vanligt recept med nyckelordet `Dryck` (roten) och gärna en **typ** som barn
  (`Dryck > Vin`, `Öl`, `Cider`, `Alkoholfritt`, `Drink`). Ett rotnyckelord som heter som en
  föreslagen typ (gjort på webben utan trädet) läses också som typ, men bara `Dryck` och dess
  barn gör ett recept till en dryck. Recept-POST: `{name, description, keywords: [{id, name}...],
  servings, steps: [], internal: true}`, bilden med `PUT /api/recipe/{id}/image/` (FACTS "Fas S f").
- En **koppling** är ett nyckelord under roten `Passar med`. Drycken bär sitt eget
  (`Passar med > <dryckens namn>`, skapas första gången drycken kopplas) och varje rätt den passar
  till bär samma. Ett nyckelord under `Passar med` som ingen dryck bär är en koppling till en
  **sorts dryck** ("Kraftigt rött", `Pairing.isTypeOnly`) och visas som text. Kopplingen följer
  nyckelordets **id**, så ett namnbyte på webben bryter den inte.
- **Namnen på servern är alltid svenska** (`DrinkKeywords.DRINK`, `PAIRS_WITH`, `TYPES`), också med
  ett engelskt gränssnitt, så att hushållets telefoner hittar samma nyckelord; appen visar typerna
  på gränssnittets språk (`drinkTypeLabel`: Vin → Wine, Drink → Cocktail). Har hushållet redan en
  engelsk rot (`Beverages`/`Beverage`, `Pairs with`/`Goes with`) används den
  (`DrinkKeywords.isDrinkRoot`, `isPairsWithRoot`); "Drink" är alltid en typ, aldrig roten.
- Tandoors `POST /api/keyword/` hämtar eller skapar på namn (versaler spelar ingen roll) och
  ignorerar `parent`, och namn är unika i spacet. Därför flyttas ett nytt barn med
  `PUT /api/keyword/{id}/move/{parent}/`, ett nyckelord som redan har en annan förälder flyttas
  aldrig, och en ny sorts dryck vars namn ett annat (icke-kopplings-)nyckelord redan har nekas
  med `DrinkProblem.NAME_TAKEN` innan något köas (Tandoor skulle annars återanvända det).

**Läsningar offline** (`core:domain` `drink/DrinkIndex`, ren Kotlin): byggs ur `keyword`
(med `parent_id`), `recipe_keyword`, de osända `RECIPE_KEYWORDS`-raderna (i ordning, inte FAILED)
och `drink_draft` (`core:sync` `drink/DrinkReader.kt`). Kopplingar som bara finns i outboxen eller
i ett utkast får ett stabilt negativt id under `DrinkIndex.PENDING_ID_LIMIT`
(`pendingKeywordId(namn)`), så de syns och kan tas bort direkt. Ingen ny tabell: frågorna ligger i
`DrinkDraftDao` (`getKeywords`, `getRecipeKeywords`, `getRecipeName`, `upsertKeywords`, demofrågor).

**Skrivningar** (`OfflineFirstDrinkRepository`, `di/DrinkModule.kt`, ersätter appens
`TemporaryFasSDrinkModule`):

| Anrop | Lokalt | Outbox |
|---|---|---|
| `addPairing(recept, nyckelord)` / `removePairing` | överlägget i indexet | `RECIPE_KEYWORDS` `{"keyword:<id>": true\|false}` (väntande nyckelord: `{"pairing:<namn>": …}`), bas = motsatsen, så lägg till + ta bort tar ut varandra |
| `addNewPairing(recept, namn)` | väntande koppling (sorts dryck) | `{"pairing:<namn>": true}`; tomt namn → `NAME_EMPTY`, upptaget → `NAME_TAKEN` |
| `pairWithDrink(rätt, dryck)` (ny i `DrinkRepository`) | drycken får sitt eget nyckelord om den saknar ett, rätten samma | på båda recepten; en dryck som inte skickats än får namnet i sitt `drink_draft.keywords` |
| `createDrink(utkast)` | `drink_draft` (tillfälligt id ur `IdRewriteDao.nextLocalId(DRINK)`), fotot kopierat och skalat | `drink` CREATE `{"draft": <id>}` + `RECIPE_IMAGE` `{"file": …}` som väntar på CREATE |

`RecipeKeywordsOutboxHandler` (bok-banans, utökad) läser receptet **färskt**, tillämpar raden fält
för fält i ordning (Vill laga, `keyword:<id>` med tillfälliga id via `id_mapping`,
`pairing:<namn>` som `PairingKeywords` hittar eller skapar och flyttar), skickar **hela** listan och
lagrar svaret som detalj; inget att ändra = ingen PATCH. Så behålls ett nyckelord som en partner
lagt till under tiden. `DrinkOutboxHandler` (`drink`): CREATE läser utkastet (kopplingar som lagts
till offline följer med), säkrar `Dryck`, typerna och kopplingarna, POSTar och lagrar svaret
(drycken syns direkt, `completeCreate` tar bort utkastet och ger bildraden id); ett nytt försök
efter ett förlorat svar letar först efter drycken på namn (`recipe?query=`, med `Dryck`, inte redan
tagen). `RECIPE_IMAGE` PUTar kopian och tar bort den. `DrinkImageStore`
(`AndroidDrinkImageStore`): `ImageDecoder` → längsta sidan högst 1600 px, JPEG 85 %, i
`files/drink-images/` (hela `file`-domänen är undantagen från backup).

`refresh()` (Drycker dras ned) läser hela nyckelordslistan och `recipe?keywords_or=<Dryck>`.
**Idags förslag:** `OfflineFirstHomeRepository` tar bort drycker ur Ofta lagade, Nya och Inte lagade
på länge (Fästa och Nyligen visade får behålla dem); Kan laga nu sorterade redan bort dem
(`DefaultMakeNowRepository`). **Demoläget** (`drink/DemoDrinks.kt`, anropas av `DemoSeeder` och skrivs
om när demoinnehållet skrivits om): Rioja Crianza (Vin) till köttfärssåsen och köttbullarna, Ljus
lager (Öl) och Äppelmust (Alkoholfritt) till tacon m.fl., "Friskt vitt" som sorts dryck till laxen
och kycklingen; kopplingar och nya drycker skrivs direkt i demodatabasen.

**Skärmarna** (`feature/recipes/.../drinks/`, inga Stitch-skisser: receptlistans mönster):

| Sida | Fil | Innehåll |
|---|---|---|
| Drycker (`DrinksKey(type)`) | `DrinksViewModel.kt`, `DrinksScreen.kt`, `DrinkUi.kt` | sök (namn, anteckning, typ, utan diakritiska tecken), typchips (Alla + typerna), rader med foto, typ, namn, anteckning och betyg (en TalkBack-nod), "Väntar på att skickas" för en dryck som inte skickats (öppnas inte än, meddelande), FAB Ny dryck (inte för gäst), tomt läge, inget matchar, gäst; menyn har växeln "Visa Sök på Systembolaget"; två kolumner från 720 dp, list-detail i skalet |
| En dryck (`DrinkDetailKey`) | skalet visar `RecipeDetail` | receptvyn med avsnittet nedan (kokläge, koklogg "druckit", receptarket som för alla recept) |
| Passar med / Passar till | `RecipePairingsViewModel.kt`, `RecipePairingsSection.kt` | i receptvyn efter ingredienserna och "Lägg på inköpslistan" (`RecipeDetailRoute(onNavigate)` → `RecipeDetailScreen(pairings)`, ingredienspanelen på surfplatta), så att portionerna och listan står kvar där de stod: en rätts drycker (tryck öppnar) och sorter som text, en dryck rätterna; ta bort per rad (48 dp, inte för gäst), Välj dryck/Välj rätter → väljaren; för en dryck "Sök på Systembolaget" och, utan ingredienser, "Lägg på inköpslistan" (drycken själv blir en vara; med ingredienser gäller receptarket) |
| Kopplingsväljaren (`PairingPickerKey`) | `PairingPickerViewModel.kt`, `PairingPickerScreen.kt` | rätt: drycker och sorter som kryssrader (en nod var), "Lägg till ”…”" av söktexten, Ny dryck när inga finns; dryck: rätterna; varje tryck sparas direkt; två kolumner på surfplatta |
| Ny dryck (`CreateDrinkKey(pairWithRecipeId)`, helskärm) | `CreateDrinkViewModel.kt`, `CreateDrinkScreen.kt`, `DrinkRoutes.kt` | namn (krävs), typchips, anteckning (pris, var den köps), foto: "Ta foto" (`TakePicture` till cachen via modulens `FileProvider` `${applicationId}.drinkphotos`, `res/xml/drink_photo_paths.xml`; CAMERA frågas först vid trycket, förklaringen står under knapparna, nekad = meddelande och bildväljaren) eller "Välj bild" (systemets bildväljare, ingen behörighet); "Spara drycken" fast nedanför formuläret ovanför tangentbordet; öppnad från en rätt kopplas drycken till den; resten ändras på webben (Fas 3 har redigeraren). Formuläret överlever processdöd |

**Sök på Systembolaget** (`systembolagetUrl`): bara en webblänk,
`https://www.systembolaget.se/sok/?textQuery=<namn>`, inget anrop från appen. Inställningen
`AppSettings.systembolagetLink` (`null` = inte vald: på för svenskt gränssnitt, av annars,
`systembolagetLinkShown(språk)`; nyckeln `systembolaget_link` i inställningsfilen) ändras i
Dryckers meny.

**Dryckesförslag i Idag och Veckan:** `core:ui` `drink/DrinkSuggestion.kt` (`LocalDrinkSuggestion`,
`DrinkSuggestionSlot`) är en plats som skalet fyller med feature:recipes `drinkSuggestionSlot`
(`ShellFeatures.drinkSuggestion`, null i skalets tester), eftersom feature:home och
feature:mealplan inte får se feature:recipes. `TonightCard` och `MealCard` visar "Passar med:
Rioja Crianza, Kraftigt rött" när det planerade receptet har kopplingar, och surfplattans
`MealTile` en kompakt rad (`DrinkSuggestion(compact = true)`, en rad med glaset och dryckerna,
under rutans knapp så att förslaget är en egen TalkBack-punkt; fix-ui); tryck öppnar den första
drycken som redan skickats (TalkBack säger dess namn). Utan kopplingar (och i alla tester) ritas inget.

**Skalet:** chipet **Drycker** sist i receptlistans samlingsrad (`RecipeCollection.DRINKS`;
`DrinksKey` ersätter en öppen bok/dryck som de andra samlingarna), `DrinksKey` list-panel och
`DrinkDetailKey` detaljpanel (en vald dryck ersätter den öppna och markeras i listan),
`ShellFeatures.RecipeDetail(onNavigate)`, `Drinks(selectedDrinkId)`. Ikonerna `WineBar`,
`PhotoCamera` och `Image` i `core:designsystem` `icon/TandemIconsDrinks.kt` (Material Symbols
Rounded på NOTICE-commiten, blob-hashar kontrollerade).

**Tester:** `DrinkIndexTest` (`:core:domain`), `DrinkKeywordsTest` (`:core:model`),
`PreferencesSettingsStoreTest` (Systembolaget-valet), `DtoFixturesTest` (nyckelord med förälder,
`move`, bilden; också `fas1/`), `DrinkRepositoryTest` (`:core:sync`, mot `FakeDrinkTandoor` i både
2.6.13- och 2.7.1-form: en dryck som recept med `Dryck > Vin`, `steps: []`, `internal`; koppling från
rätten och från drycken med samma nyckelord, borttagning; sorts dryck, upptaget och tomt namn,
lägg till + ta bort före synk tar ut varandra; receptet läses om före PATCH och partnerns
nyckelord blir kvar; en dryck skapad offline med foto, kopplad före synk, sedan skickad med
omskrivna id; gäst; demoläget utan nät; skalningen), `DemoAndAccountsTest` (tre demodrycker),
`DrinkViewModelsTest` (`:feature:recipes`), `DrinkScreenshotTest` och `DrinkAccessibilityTest`
(`DrinkShot`: telefon stående och liggande, surfplatta i båda orienteringarna och list-detail,
mörkt, teckenstorlek 2, svenska och engelska, tomt, gäst, demo); nya referensbilder under
`feature/recipes/src/test/screenshots/drinks/`, och de tre `books/*list_collections*` har nu chipet
Drycker.
<!-- /Fas S drycker -->

<!-- Fas S skanning -->
## Skanning – streckkod, kvitto och granskningslistan (`:feature:scan`, `:core:domain`, Fas S)

Skanningsbanans del av Fas S (#27 streckkod, #44 kvitto; plan §8.8 "Skanning", B21). Datadelen
(`FoodAliasRepository`, `BarcodeLookup`, Open Food Facts-klienten) kommer från hemma-data-banan
(avsnittet ovan) och används som den är; skanningen lägger bara till UI:t och den rena logiken.

**Kameran** (`camera/Camera.kt`): CameraX genom camera-views `LifecycleCameraController`
(analys för streckkoder, fotografering för kvitton), bunden till skärmens livscykel. ML Kit med de
**bundlade** modellerna (`engine/ScanEngines.kt`): `BarcodeEngine` (EAN-13/EAN-8/UPC-A/UPC-E, en
bildruta åt gången, `STRATEGY_KEEP_ONLY_LATEST`) och `ReceiptTextEngine` (latinsk text med rutor,
`TextFragment`). Behörigheten frågas **i sammanhanget**: skärmen förklarar först varför
(`CameraAccess.NOT_ASKED`), nekad (`DENIED`) förklarar igen, "fråga inte igen" (`BLOCKED`) länkar
till appens sida i Androids inställningar, och utan kamera (`UNAVAILABLE`) finns bara bildväljaren.
**Systemets bildväljare** (`PickVisualMedia`, ingen lagringsbehörighet) finns på varje
skanningsskärm. Skärmarna är tillståndslösa och får förhandsvisningen som en plats (`preview`), så
skärmbildstesterna ritar `CameraPlaceholder` i stället.

**Streckkod** (`barcode/`, `BarcodeScanViewModel`): kontinuerlig skanning; samma kod ignoreras
medan kameran ser den (inom 3 s, `RESCAN_AFTER_MILLIS`), och samma kod igen efter det räknas som en
förpackning till (raden får mängd 2, 3 …, kortet säger "3 st"; fix-ui). Varje ny eller räknad kod
ger haptik (`HapticFeedbackType.Confirm`) och kortet läses upp (live region). Uppslaget: inlärt
alias (`FoodAliasRepository.find`, inget anrop) → `BarcodeLookup.lookup` (Open Food Facts, bara
koden; ett uppslag online läser också om spacets alias, så aliaset kontrolleras igen efteråt och en
kod som telefon A just lärt sig känns igen på telefon B) → produktnamnet ger förslag bland spacets
livsmedel (`FoodMatcher`). Lägen: `KNOWN`, `PRODUCT`, `NOT_FOUND`, `OFFLINE`, `FAILED`. Kortet har
förslagen, väljaren (sök eller "Skapa ”…”"), platsen och bäst före-snabbvalen
(`ExpiryChoice.forLocation`). **En** förpackning: "Lägg i Kyl" sparar direkt (känd kod = högst 3
tryck: plats, datum, spara; `aKnownCodeIsInThePantryInThreeTaps`) eller "Lägg på inköpslistan";
**flera**: "Granska n varor" öppnar granskningslistan. Koden lärs in vid sparandet.

**Kvitto** (`receipt/`, `ReceiptScanViewModel`): ett eller flera foton (ett långt kvitto i delar),
eller en bild ur galleriet; texten läses i minnet och bildrutan stängs direkt. "Läs kvittot" kör
`ReceiptLayout` + `ReceiptParser` och matchningen (`ScanMatcher.receiptRows`: inlärt kvittonamn,
annars förslag ur livsmedlen, annars okänd) och öppnar granskningslistan. Tillbaka utan att spara
och utan nytt foto öppnar samma granskning igen (med ändringarna). Inga varurader = `NO_ITEMS`,
ingen text = `NO_TEXT`.

**Kvittoheuristiken** (`:core:domain` `scan/`, rena, JUnit 5):

| Typ | Innehåll |
|---|---|
| `TextFragment`, `ReceiptLayout` | ML Kits rader med rutor → kvittorader efter geometri (vertikala mitten inom ca 0,6 radhöjd, vänster till höger, två mellanslag); flera foton i ordning, där raderna som ett foto upprepar från slutet av det förra (överlappet, högst 8) tas bort |
| `ReceiptLineFilter` | en rad → `ReceiptLineKind`: summa/totalt/att betala/avrundning, moms (också momstabellen), pant (bara i början av raden: "Läsk inkl pant" är en vara), rabatt/kampanj/extrapris/"2 för 30"/negativt pris, kort/kontant/swish/växel/maskerade kortnummer, medlem/stammis/bonus/poäng (`LOYALTY`), datum och tid (`DATE`), butikens sidhuvud och sidfot, rader utan bokstäver (bara pris), och vikt-/antalsrader (`QUANTITY`) |
| `ReceiptParser` | varor med mängd: en vikt- eller antalsrad ("1,234kg*24,90kr/kg", "2 st x 54,90") hör till varan ovanför, eller till namnraden utan pris strax före (lösvikt, Lidls flerköp); ett namn utan pris följt av en rad med bara pris är en vara; i raden själv antal på slutet ("2 x 21,90"), vikt ("1,23 kg") eller förpackning ("5DL", "1,5L", "12P", "2 × 500G" = 1000 g). Namnet är raden som den står (utan pris, momsbokstav, markeringar och siffersekvenser på 8+ siffror): det blir också det inlärda aliaset, så det måste vara detsamma nästa gång butiken skriver det |
| `ReceiptNormalizer` | namnet → sökord för livsmedlen: gemener, utan tal, storlekar och procent, butikernas förkortningar utskrivna och ord utan betydelse borta (eko, krav, butiksmärken, förpackningsord). **Orden ligger i datafilen** `core/domain/src/main/resources/casa/moller/tandem/core/domain/scan/receipt-words.txt` (`kort = långt`, `- ord`), läst med en absolut sökväg (R8 byter paketnamn) |
| `FoodMatcher` | `rank`/`best` (från `STRONG` = 70 väljs livsmedlet): exakt, ett av orden, alla ord, samma ord i plural, sista delen av ett sammansatt ord ("vispgrädde" → "grädde"), början eller del; `search` för väljaren (det inskrivna, början först) |

Testerna (`ReceiptParserTest`, `ReceiptLineFilterTest`, `ReceiptLayoutTest`, `FoodMatcherTest`)
använder **syntetiska** kvitton i ICA:s, Coops, Willys, Hemköps och Lidls upplägg (påhittade
butiker, varor och priser, bara nollor som nummer). Kravet "minst 80 % rätt andra gången samma
butik används" (plan §10) bygger på inlärningen: en rad som kopplats och sparats lärs in som
`FOOD_ALIAS` med den tryckta texten, och samma text matchas nästa gång direkt
(`theSecondTimeTheSameStoreIsUsedTheLearnedNamesMatch`; 20 varurader ger 20 varor i
`twentyItemLinesGiveTwentyItems`).

**Den gemensamma granskningslistan** (`review/`, används också av ai-foto-banans foto av kylen):

- `session/ScanSessionStore` (`@Singleton`, bara i minnet: kvittots eller fotots text når aldrig
  disken eller det sparade läget). En skanner gör så här:
  1. `create(source, locationId, items)` med en `ScanReviewItem` per sak den hittat;
  2. `onNavigate(ScanReviewKey(id))`;
  3. observerar sessionen: när `ScanSession.saved` är satt har granskningen sparat och stängt
     sig själv; skannern stänger sig (kvitto, foto av kylen) eller börjar om (streckkod) och
     `remove`ar sessionen.
- `ScanReviewViewModel` + `ScanReviewScreen` (publik, tillståndslös) + `ReviewEditLayout` (raden
  som ark på telefon, som panel bredvid listan från 840 dp). Rader: "Att granska" (ingen mat än),
  "Klara", "Hoppas över"; varje rad är **en** TalkBack-nod ("grädde, 5 dl, Kyl, går ut 5 nov.,
  Känd, kvittorad GRÄDDE 36% 5DL") med åtgärderna Ändra, Hoppa över/Ta med och Ta bort. Ändra:
  livsmedel (förslag, sök, "Skapa"), mängd (decimalkomma eller -punkt), enhet, plats, bäst före,
  "Kom ihåg raden" och "Ta med raden". "Spara n varor i skafferiet" är fäst under listan och är det
  **enda** som skriver (`ScanSaver.toPantry`: lär in koden eller kvittoraden när användaren kopplat
  den, aldrig ett alias som redan finns och aldrig foto av kylen, sedan en lagerpost per rad).
- **Foto av kylen** (ai-foto-banan): skapa sessionen med `ScanSource.FRIDGE` (rader med
  `confidence`); granskningen visar då påminnelsen att AI:n kan missa varor eller hitta på sådana
  som inte finns (`scan_review_ai_*`), och inget lärs in. Egna filer, t.ex. `fridge/`, och grenen
  `FridgeScanKey` i `ScanRoutes.kt`.

**Integritet:** fotot läses i minnet och stängs (`ReceiptTextEngine.read(ImageProxy)` stänger
bildrutan), sparas aldrig; den igenkända texten finns bara i `ReceiptScanViewModel` tills
granskningen öppnas (inte i `SavedStateHandle`), och bara varurader når granskningen. Kort- och
medlemsrader klassas bort och långa sifferföljder tas bort ur namnen. Inget loggas.

**Demo, gäst och offline:** i demoläget fungerar ML Kit (inget nät) och uppslagen går mot
demodatan (`BarcodeLookup` frågar aldrig Open Food Facts; livsmedlen är demorecepternas). En gäst
kan skanna men inte spara (inga sparknappar, `ReadOnlyBanner`; förvaren svarar `READ_ONLY`).
Offline: aliasen och livsmedlen finns på enheten, okända koder väljs för hand (`OFFLINE`) och
sparandet köas. Utan platser (Hemma aldrig öppnad online) anropas `PantryRepository.refresh()` och
sparandet säger `tandem.scan.no-location`.

**Avvikelser:** "livsmedelssök" görs på enheten över spacets synkade livsmedel
(`RecipeRepository.observeFoods`) i stället för Tandoors sök-API, så att det fungerar offline och i
demoläget (en ny vara skapas av Tandoor vid sparandet). `ReceiptLineKind` fick `QUANTITY`,
`LOYALTY` och `DATE` (bara skanningen använder typen). Ikonerna (`scan_ic_*`, Material Symbols vid
samma commit som `core:designsystem`) ligger i modulen, som hemma-ui-banans `pantry_ic_*`.

**Tester:** `BarcodeScanViewModelTest`, `ReceiptScanViewModelTest`, `ScanReviewViewModelTest`
(fakes ur `core:testing`), `ScanScreenTest` (Compose), `ScanScreenshotTest` (39 referensbilder i
`feature/scan/src/test/screenshots/scan/`: telefon stående och liggande, surfplatta i båda
orienteringarna, ljust och mörkt, svenska och engelska, teckenstorlek 2) och
`ScanAccessibilityTest` (ATF för varje skärm och läge).
<!-- /Fas S skanning -->

<!-- Fas S ai-foto -->
## Foto av kylen och Inställningar → AI (`:core:ai`, `:core:datastore`, `:feature:scan`, Fas S, ai-foto)

Banans del av Fas S (#45, plan §8.8 "Foto av kylen", B22). Funktionen är **experimentell** överallt
där den syns: titeln ("Foto av kylen (experimentell)", "AI (experimentellt)"), chippet
"Experimentell" på sidan och i inställningarna, varningen första gången och påminnelsen i
granskningslistan.

**Beslut (dokumenterat här):**

- **Utan nyckel är ingången dold** (Hemmas chip "Foto av kylen (experimentell)" visas bara när
  `AiSettings.fridgePhotoAvailable`, och aldrig i demoläget eller för en gäst, hemma-ui-banans
  `PantryViewModel`). Öppnas sidan ändå utan nyckel (en gammal back stack) visar den "Lägg in en
  AI-nyckel under Inställningar" med en knapp till `AiSettingsKey`.
- **Demoläget:** sidan förklarar att funktionen är avstängd (ingen kamera, ingen varning), "Testa
  nyckeln" är avstängd, och `DefaultFridgeVision` svarar `DemoMode`/`DEMO_MODE` utan anrop.
  Inställningarna går att ändra (de gäller enheten).
- **Gäster** kan fotografera (nyckeln är enhetens, inte Tandoor-kontots) men inte spara:
  granskningslistan är skrivskyddad för dem som för kvitton och streckkoder.
- **Varje AI-rad är ett förslag:** en träff (inlärt namn eller ett livsmedel som passar) visas
  alltid som "Förslag", aldrig "Känd"; rader med `confidence < 0,6` (`LOW_CONFIDENCE`) börjar som
  överhoppade och märks **"Osäker"** (chip + TalkBack), AI:ns anteckning ("delvis skymd") visas på
  raden, och inget från AI:n lärs in som alias. "Spara n varor" är bekräftelsen.
- **Varningen** ("AI:n kan missa varor eller tro att något finns där som inte finns …") är en
  dialog som måste kvitteras (`AiSettingsRepository.acknowledgeWarning`, sparas) innan första
  fotot; "Inte nu" stänger sidan. Ingen kamera binds och inget foto skickas före kvitteringen.
- **Inställningen gäller enheten**, inte Tandoor-kontot (en egen fil); "Rensa appdata" tar bort
  nycklarna och AI-inställningarna (`DefaultAccountRepository.clearAppData`).

**Flödet** (`feature:scan` `fridge/`): CameraX-foto (`IMAGE_CAPTURE`) eller systemets bildväljare →
`FridgePhoto` i minnet på `Dispatchers.Default` (kamerans JPEG avkodas med `inSampleSize`, roteras
efter `rotationDegrees`, bildväljarens via `ImageDecoder` som tillämpar EXIF-orienteringen; längsta
sidan högst **1600 px**, **JPEG 85 %**, kodas om utan metadata och `JpegMetadata.strip` tar bort
APP1–APP15 och COM för säkerhets skull) → `FridgeVision.recognize(jpeg, språk)` → `fridgeRows`
(`FOOD_ALIAS` via `ScanMatcher.learned`, annars `suggested` bland spacets livsmedel) →
`ScanSessionStore.create(FRIDGE, …)` → den gemensamma granskningslistan → skafferiet. Fotot finns
bara i åtgärden som bär det och i anropet: det skrivs aldrig till fil, hamnar aldrig i tillståndet
(`PhotoReady.toString()` visar bara storleken) och loggas inte. Ett avbrutet svar (gränsen för
svarets längd) ger de rader som hann komma och kortet "Listan kan vara ofullständig"
(`ScanSession.truncated`). Inga automatiska omförsök: varje fel har ett eget kort (fel nyckel,
modellen finns inte, försök igen senare, "AI:n ville inte tolka bilden", inget svar, svaret gick
inte att läsa, ingen mat hittades, bilden gick inte att läsa).

**Inställningar → AI** (`feature:scan` `aisettings/`, `AiSettingsKey`; raden "AI (experimentellt)"
i Mer → Inställningar, en sida bredvid listan på breda fönster): tjänst (Claude, Gemini, OpenAI eller
Av), nyckeln (lösenordsfält med visa/dölj och "Klistra in"; texten hålls med `remember`, **inte**
`rememberSaveable`, så den aldrig hamnar i sparat läge, och töms när nyckeln sparats; "Spara
nyckeln", "Testa nyckeln", "Ta bort nyckeln" med fråga), modellen (tomt = tjänstens standard,
redigerbar), egen bas-URL (valfri, bara `https://` utan användarnamn, fråga eller fragment; för en
proxy eller kompatibel server och för röktestet), och texten om vart fotot går och att kostnaden dras
från användarens eget konto. Standardmodeller: `claude-opus-5-5` (Claude), `gemini-2.5-flash-lite`
(Gemini), `gpt-5-nano` (OpenAI). Modell och bas-URL sparas per tjänst.

*Varför de här standardmodellerna* (B22: Gemini och OpenAI som Tandoors AI-import; kontrollerat
mot Tandoors publika källkod och dokumentation i komplettering-2): Tandoor har ingen
standardmodell på servern, man väljer modell när man skapar en AI-leverantör. Webbens
leverantörsredigerare (`vue3/src/components/model_editors/AiProviderEditor.vue`) föreslår de
modeller som enligt `docs/features/ai.md` "har testats och fungerar med Tandoor": i 2.6.13
`gemini-2.5-pro`, `gemini-2.5-flash`, `gemini-2.5-flash-lite`, `gpt-5`, `gpt-5-mini` och `gpt-5-nano`;
i 2.7.1/2.7.2 samma OpenAI-modeller och Gemini som `gemini-pro-latest`, `gemini-flash-latest` och
`gemini-flash-lite-latest`. Dokumentationens exempel (`gemini-2.5-flash`, `gpt5.2-mini`) är bara
exempel, och `gpt5.2-mini` finns inte i listan (OpenAI:s modell-id har bindestreck). Appen tar
därför den **minsta testade modellen** hos varje tjänst: kostnaden dras från användarens eget
konto, och att känna igen varor i ett kylskåp kräver ingen större modell. Gemini fästs på
`gemini-2.5-flash-lite` (ur 2.6.13:s lista) i stället för aliaset `gemini-flash-lite-latest`, så att
modellen inte byts under användaren. Den som vill ha en större modell skriver något annat namn ur
listan (t.ex. `gemini-2.5-flash`, `gemini-flash-latest`, `gpt-5-mini`) i fältet Modell; det sparas
per tjänst.

**Nyckeln** (B22): `core:datastore` `EncryptedAiKeyStore` (`files/datastore/secure_ai_keys.pb`, ett
dokument krypterat med samma Keystore-AEAD som kontona, associated data bunden till filen; den
anropar **aldrig** `AeadProvider.reset`, eftersom nyckeluppsättningen delas med kontona: ett oläsligt
dokument läses som "inga nycklar"), `AiPreferencesStore` (`files/datastore/ai_settings.preferences_pb`,
ingen hemlighet). Båda omfattas av backupundantaget (hela `file`-domänen). `AiSettingsRepository`
(`core:ai` `DefaultAiSettingsRepository`) är skrivskyddat för nyckeln och godtar bara en rad synlig
ASCII (en nyckel med radbrytning eller mellanslag skulle annars ge ett OkHttp-fel som citerar
headervärdet). Bara `core:ai` läser nyckeln, genom `AiKeyStore.useKey`. Tester använder bara
`sk-test-not-a-real-key`.

**Tjänsterna** (`core:ai`, samma resultat `{"items": [{name, amount?, unit?, confidence 0..1, note?}]}`,
samma prompt: bara synliga varor, på UI-språket, inga gissningar om dolda saker eller märken;
`FridgePrompt` med ett schema per dialekt och en tolerant tolkning som också räddar hela poster ur
ett avbrutet svar):

| Tjänst | Anrop | Strukturerat svar | "Testa nyckeln" |
|---|---|---|---|
| Claude | Anthropics Java-SDK `anthropic-java` (aldrig rå HTTP): `client.beta().messages().create`, bilden som `BetaImageBlockParam` + `BetaBase64ImageSource`, `max_tokens` 16000, ingen `thinking` (adaptivt är modellens standard), `BetaOutputConfig` effort `MEDIUM` + `BetaJsonOutputFormat` (ett JSON-schema, ingen reflektion över egna klasser efter R8), `fallbacksDefault()` med beta `server-side-fallback-2026-07-01`; `stopReason` `refusal` → "AI:n ville inte tolka bilden", `max_tokens` → avbrutet; fel efter `errorType()` (autentisering → fel nyckel, rate limit/överbelastad/betalning → försök senare, not found → modellen) | `output_config.format` | `client.models().retrieve(modell)` |
| Gemini | REST `POST {bas}/models/{modell}:generateContent`, `x-goog-api-key`, bilden som `inlineData` | `generationConfig.responseMimeType` + `responseSchema` (OpenAPI-delmängden, `nullable`) | `GET {bas}/models/{modell}` |
| OpenAI | REST `POST {bas}/responses`, `Authorization: Bearer`, bilden som `input_image` (data-URL), `store: false` | `text.format` `json_schema` `strict` | `GET {bas}/models/{modell}` |

Officiella bas-URL:er (`AiProvider.officialBaseUrl`, en egen bas-URL ersätter exakt den delen):
`https://api.anthropic.com`, `https://generativelanguage.googleapis.com/v1beta`,
`https://api.openai.com/v1`. Gemini och OpenAI går på `core:ai`s **egen** OkHttp-klient
(`AiHttpClient`: inga Tandoor-interceptors, headers, token eller cookies, inga omförsök, inga
omdirigeringar, 120 s), Claude på SDK:ns egen klient (`maxRetries(0)`). Svaren läses som
kotlinx.serialization-träd (inga DTO-klasser för R8 att döpa om). Dokumentationen som formerna
kontrollerades mot (2026-10-30): <https://ai.google.dev/api/generate-content>,
<https://ai.google.dev/api/models>, <https://ai.google.dev/gemini-api/docs/api-errors>,
<https://developers.openai.com/api/docs/guides/structured-outputs>,
<https://developers.openai.com/api/docs/guides/images-vision>,
<https://developers.openai.com/api/reference/resources/models/methods/retrieve>; Claude-klassernas
namn kontrollerades mot `anthropic-java-core-2.72.0.jar` (Maven Central, `.sha1` kontrollerad).

**Röktestet** (`PhaseSAiSmokeTest`, minifierad app): loggar in, Mer → AI (experimental) → Claude,
den fejkade Anthropic-endpointen i `FakeTandoor` (`FakeAnthropic`, `/v1/…`, samma test-CA) som egen
bas-URL, den fejkade nyckeln sparas ("Key saved"), "Test the key" → "The key works"; servern ska ha
fått `GET /v1/models/claude-opus-5-5` med rätt `x-api-key`, `anthropic-version` och **utan**
`Authorization`. Det visar att SDK:ns klient, Jackson och modelltyperna fungerar efter R8.

**Bindningar:** `core:ai` `AiModule` binder `FridgeVision` och `AiSettingsRepository`,
`core:datastore` `DatastoreModule` `AiKeyStore` och `AiPreferencesStore`. Det var den sista
tillfälliga bindningen: `app/.../di/TemporaryFasSModule.kt` är borttagen.

**Tester:** `core:ai` `ClaudeFridgeVisionClientTest`, `RestFridgeVisionClientsTest` (MockWebServer:
lyckat, fel nyckel, rate limit, vägran/blockerad, trasig JSON, timeout, avbrutet, modellen saknas,
"Testa nyckeln"), `FridgePromptTest`, `FridgeVisionTest` (valet av tjänst, demo, storlek),
`DefaultAiSettingsRepositoryTest`; `core:datastore` `EncryptedAiKeyStoreTest` (krypterat på disk,
oläsligt dokument utan nollställning), `PreferencesAiPreferencesStoreTest`; `feature:scan`
`FridgeScanViewModelTest`, `AiSettingsViewModelTest` (nyckeln aldrig i tillståndet eller i en
åtgärds text, borttagning, testet, demo), `FridgePhotoTest` (1600 px, rotation, ingen EXIF),
`FridgeScreenTest` (varningen, vägen till nyckeln, lösenordsfältet), `FridgeScreenshotTest`
(referensbilder `phone_fridge_*`, `phone_ai_settings_*`, `tablet_*fridge*`, `tablet_*ai_settings*`
i `feature/scan/src/test/screenshots/scan/`) och `FridgeAccessibilityTest` (ATF för varje läge,
dialogerna också).
<!-- /Fas S ai-foto -->

<!-- Fas S rester -->
## Fas 2:s rester (Fas S, rester)

Fas 2:s öppna punkter (se "Integration av Fas 2", "Kvar"), utan schemaändring:

- **Ingen dubbel synk när ett konto läggs till.** En inloggning från introt gör kontot aktivt
  direkt, och `SyncStarter` begärde då en `ACCOUNT_CHANGED`-synk medan introt väntade på
  "Fortsätt", varefter introts `FIRST_SYNC` gjorde samma fulla synk igen. Nu hoppar `SyncStarter`
  över `ACCOUNT_CHANGED` för ett konto som lagts till för mindre än `SyncStarter.JUST_ADDED`
  (10 min) sedan och aldrig avslutat en synk (ingen `sync_state` `last_sync`):
  `SyncStarter.syncsOnAccountChange(addedAt, lastSuccess, now)`, testad i `SyncScheduleTest`. Ett
  byte till ett konto som synkat förut, eller som lades till för länge sedan men vars första synk
  aldrig blev klar, synkar som förut. Byte från demoläget begär synken i `DefaultAccountDirectory`
  som tidigare.
- **`id_mapping` rensas.** `IdRewriteDao.pruneMappings(account, createdBefore)` tar i **en**
  transaktion bort mappningar äldre än `IdRewriteDao.MAPPING_RETENTION_MILLIS` (30 dagar efter
  att CREATE:ns omskrivning blev klar, `created_at`) som inget längre behöver. Kvar blir:
  det **lägsta** tillfälliga id:t per slag (`nextLocalId` läser det, så ett id delas aldrig ut två
  gånger); mappningar vars objekt har en väntande outboxrad (samma `entity`/`local_id`); alla
  mappningar av ett slag medan en CREATE av det slaget väntar (`claimedServerIds` vid förlorade
  svar); mappningar vars id står som text i någon outboxrads payload, bas eller `refs`
  (referenser, `keyword:<id>`, `{"draft": <id>}`; en textträff räcker, så hellre kvar för länge);
  och mappningar vars id fortfarande står i en lokal tabell (`IdRewriteDao.stillReferenced`: raden
  själv eller en referens, för alla slag med offline-CREATE, Fas S:s platser, poster, alias,
  nyckelord och drycker inräknade). `SyncEngine` rensar efter outboxen, högst en gång per dygn
  (`SyncKeys.ID_MAPPING_PRUNE`). Ett nytt slag med offline-CREATE behöver en rad i
  `stillReferenced` (okända slag rensas aldrig). Tester: `IdMappingPruneTest` (`:core:database`),
  `SyncEngineTest.aRunPrunesOldMappingsNothingNeedsOnceADay`.
- **Röktest för hushållet** (`Phase2HouseholdSmokeTest`, se "Release-röktest"). Det hittade ett fel:
  hushållsvarningen kom först efter den periodiska synken (upp till 15 min efter inloggningen),
  eftersom `DefaultSpacePermissionsRepository` krävde `ServerStatus.checkedAt`, som bara
  versionskontrollen (`refresh`, periodisk synk) sätter. Nu krävs `ServerStatus.capabilitiesResolved`
  (ny, `:core:model`, standard `false`): förmågorna är lösta med serverns `space/current`
  (`ensureCapabilities`, varje synks serverkontroll) och inte bara härledda ur versionen.
  `SpacePermissionsTest.theWarningShowsRightAfterTheFirstSync`.
- **Bottenarken som fönster.** Skärmbilds- och ATF-testerna tog arken bara som innehåll.
  `ShoppingSheetWindowTest` (receptets inköpsark stående och liggande, lägg till-arket) och
  `MealPlanSheetWindowTest` (Veckans flyttark stående och liggande) öppnar de riktiga
  `ModalBottomSheet` och tar bild av hela skärmen med alla fönster (Roborazzis
  `captureScreenRoboImage`: skrim, arkets läge, draghandtag och insättningar) och kör
  `assertAccessible` på varje fönster (arket är en egen rot). Referensbilderna heter
  `*_window_*`. "Planera måltid" är inget ark sedan 0.3.0 (fix-ui, `PlanMealKey` är en hel sida)
  och prövas som sida.
- **Receptets inköpsark liggande.** I ett ark lägre än `COMPACT_SHEET_HEIGHT` (480 dp, telefon
  liggande) står rubrik och portioner på en rad och "Avbryt" bredvid "Lägg till n varor", så
  raderna får plats att rulla (förut fyllde rubriken, portionerna, chipsen och de fasta knapparna
  hela arket). `RecipeShoppingSheetLayout` mäter med `BoxWithConstraints`; innehållet utan fasta
  knappar (`RecipeShoppingContent`) är oförändrat. Omtagen referensbild:
  `phone_landscape_recipe_shopping_pinned_dark`; ny ATF-kontroll
  `ShoppingAccessibilityTest.recipeSheetPinnedLandscapeDark`.
<!-- /Fas S rester -->

<!-- Fas S integration -->
## Integration av Fas S (0.4.0)

- **Inga tillfälliga bindningar kvar:** `TemporaryFasSModule.kt` togs bort av banorna (ai-foto
  sist), och `core:ui` `PlaceholderPage` med sin sträng är borta (ingen sida använder den).
  Alla gränssnitt i Fas S binds av `:core:sync` (`PantryModule`, `DrinkModule`) och `:core:ai`
  (`AiModule`); `:core:datastore` ger `AiKeyStore` och `AiPreferencesStore`.
- **Ingångarna** (som grunden bestämde): Mer → Hemma först (Hemma → Kan laga nu, Basvaror, Packa
  upp, skannrarna och, med en AI-nyckel, foto av kylen), Mer → Inställningar → AI
  (experimentellt), Idag ("Kan laga nu", "Går ut snart" och kvällens dryckesförslag), Handla
  ("Packa upp"), Recept → Drycker, receptvyn ("Passar med"/"Passar till") och Veckans
  måltidskort (dryckesförslaget). Kokläget har "Tog något slut?" efter Klart!.
- **Gäster** kan inte ändra något i skafferiet, basvarorna, Packa upp, granskningslistan,
  kopplingarna eller Ny dryck (repositoryn svarar `READ_ONLY` innan något sparas och sidorna visar
  läsläget); foto av kylen får tas men inte sparas. **Demoläget** har skafferi, drycker och Kan
  laga nu på enheten och anropar aldrig Tandoor, Open Food Facts eller en AI-tjänst.
- **Kontobyte:** appen nycklar skalet per konto (`AppDestination.Shell(source)`), så Hemma, en
  öppen granskning och skannrarna börjar om; skafferiets synk (`PantrySyncStep`), Kan laga nu
  (`make_now` per konto) och outboxen följer det aktiva kontot som Fas 2:s tabeller. AI-nyckeln
  hör till enheten och följer inte med kontot (tas bort med "Rensa appdata").
- **Diagnostik:** `OutboxKind` fick `PANTRY` (`inventory_location`, `inventory_entry`),
  `LEARNED_ALIAS` (`food_alias`), `DRINK` (`drink`: CREATE och `RECIPE_IMAGE`) och `PAIRING`
  (`RECIPE_KEYWORDS` med bara `keyword:<id>`/`pairing:<name>`, och `keyword`). En
  `RECIPE_KEYWORDS`-rad med "Vill laga" (`keywords`) eller utan fält räknas som Vill laga
  (`OutboxHealthTest`). `BATCH_ON_HAND` hör till Livsmedel som förut.
- **Licenser:** biblioteksraden (Apache 2.0) nämner CameraX, `kotlin-reflect`, Jackson,
  OpenTelemetry API, victools JSON Schema Generator och Swagger annotations; nya rader för
  Anthropic Java SDK (MIT, texten ur jar-filen) och Google ML Kit (ML Kit Terms of Service, med
  komponentnamnen ur paketens `third_party_licenses.json`; de fullständiga texterna, 1–2 MB per
  paket, ligger inte i appen). Filerna i `core/designsystem/.../assets/licenses/` och NOTICE.txt;
  `BundledLicenseTest` kräver en text per rad. Referensbilderna `phone_licenses_dark` och
  `tablet_licenses_dark` togs om.
- **Testkrok för Open Food Facts:** `core:network` deklarerar `@OpenFoodFactsBaseUrl` som valfri
  (`@BindsOptionalOf`); bara byggtypen `minified` (röktestets paket `casa.moller.tandem.minified`)
  binder den, i `app/src/minified/kotlin/.../SmokeEndpointsModule.kt`, till
  `https://localhost:47654/` (röktestets falska Open Food Facts med test-CA:n). Debug, release och
  play saknar bindningen och anropar alltid `https://world.openfoodfacts.org/`.
- **Surfplatta:** varje ny sida har referensbilder i båda orienteringarna; integrationen lade till
  `tablet_portrait_pantry_entry_dark_sv`, `tablet_unpack_dark_sv`, `tablet_staples_light_sv`,
  `tablet_portrait_staples_dark_sv`, `tablet_portrait_detail_pairings_dark_sv` och
  `tablet_portrait_shopping_unpack_light_sv`.
- **Release-röktestet** täcker Fas S:s "Klart när", se "Release-röktest" (Fas S). Det hittade
  tre fel som enhetstesterna inte kunde se: R8 tog bort DTO:er som bara är en suspend-funktions
  returtyp (kopplingens `move`, dryckens foto), Open Food Facts-svaret och Gemini/OpenAI-svaren
  lästes på huvudtråden (`NetworkOnMainThreadException`), och foto av kylen gick inte att nå med
  ett tomt skafferi. `DefaultBarcodeLookup` skriver nu felets typ (aldrig koden) i enhetens logg.
- **Kvar (avsiktligt eller utanför fasen):** APK:n är ca 77 MB (ML Kit för fyra ABI, beslutat att
  behålla dem, se "APK-storlek"). Kameravägen (CameraX-förhandsvisning, ML Kit på
  levande bilder) prövas bara på en riktig telefon; röktestet går via galleriet. "80 % rätt andra
  gången samma butik används" är bara visat med syntetiska kvitton och inlärda alias, inte mätt på
  riktiga kvitton. Gemini och OpenAI är byggda efter dokumentationen och prövas bara mot falska
  servrar (inga riktiga AI-anrop i CI; sedan kompletteringen också i röktestet under R8). ML Kits
  fullständiga licenstexter (1–2 MB) ligger inte i appen, bara komponentnamnen och länken.
  (Syskon- och barnersättningar i lagret, `POST food/` med ett befintligt namn och typernas
  ordning med engelska rättades i "Komplettering av Fas S"; basvaran som markerades som hemma
  fast den avbockats offline rättades i komplettering-2.)
<!-- /Fas S integration -->

<!-- Fas S fix-data -->
## Fas S-granskningen: data (fix-data)

Granskningen av Fas S hittade fel i datalagret; de rättades före taggningen av 0.4.0. Skafferiet,
Kan laga nu, Packa upp och streckkoden står i "Skafferiet – data och synk" ovan. Resten:

- **Outboxen** (`OutboxDao.enqueue`, `OutboxSender`): en sammanslagen rad ärver det nyare av två
  beroenden; en rad vars referens bara väntar på en CREATE som ligger senare i kön väntar på den
  (`depends_on`) och tömningen fortsätter, i stället för att kontots hela outbox fastnar (en
  misslyckad CREATE gör raden FAILED). `BATCH_ON_HAND` slås aldrig ihop förbi en nyare `PATCH`
  av samma livsmedel (Handlas `food_onhand`), så serverns *har hemma* slutar som enhetens.
- **Basvaror** (`resolvePending`): skrivs för det konto som synkas, aldrig för det som råkar vara
  aktivt; byter användaren konto medan livsmedlet skapas avbryts det (`SyncStop.SourceChanged`).
- **Drycker:** `PairingKeywords` svarar med serverns namn (`KeywordRef`): dryckens CREATE skickar
  hushållets egen rot ("Beverages") och typen som servern stavar den, och `RECIPE_KEYWORDS`
  lägger till nyckelord **bara med id** (FACTS "Fas S c"), så ett gammalt namn i cachen eller
  användarens versaler aldrig döper om ett nyckelord. Ett omförsök letar efter ett förlorat svar
  bara om receptets POST kan ha gått iväg (`sync_state` `drink_posted:<id>`), och bara bland den
  här användarens recept skapade efter ändringen: aldrig någon annans dryck med samma namn, och
  fotot hamnar aldrig på den. En koppling som görs medan dryckens CREATE skickas (eller efter ett
  försök) köas också för receptet med dryckens tillfälliga id efter CREATE:n; `completeCreate`
  ger den receptets id. Exporten av väntande ändringar har dryckens innehåll (`drink`: namn,
  beskrivning, portioner, nyckelord, `photo`) och fotot bara som `{"photo": true}`, aldrig sökvägen.
  Fotokopiorna i `files/drink-images/` tas bort med kontots rader (`AccountMirror`) och när inget
  konto finns kvar.
- **Claude** (`ClaudeFridgeVisionClient`): varje anrop följer aldrig en omdirigering
  (`RequestOptions.followRedirects(false)`; en 3xx är ett misslyckat anrop), så nyckeln och fotot
  aldrig går till en annan värd bakom en egen bas-URL. Att lämna sidan avbryter anropet direkt:
  SDK:ns blockerande anrop körs bredvid korutinen och en avbrytning stänger anropets socketar
  (`ClosableSockets`, plattformens TLS som förut); prövat mot en HTTPS-MockWebServer.
- **Inte i den här banan:** typchipsen i Drycker och Ny dryck sorteras fortfarande efter de svenska
  servernamnen (en ändring i `:feature:recipes`); kamerans tillfälliga fil i `cache/drink-camera`
  tas bort av `:feature:recipes`, inte här; Idag och Hemma har kvar sina egna namnfilter för
  drycker, men `MakeNowRepository` släpper redan alla drycker enligt `DrinkIndex`.
<!-- /Fas S fix-data -->

<!-- Fas S fix-ui -->
## Granskningen av Fas S: skärmarna (fix-ui)

Rättelser efter granskningen av 0.4.0 i `feature/**`, `core:ui` och några små block utanför
(nämnda nedan):

- **Ingen telemetri från ML Kit** (plan §8.8): de bundlade ML Kit-biblioteken drar in Googles
  `datatransport` (Clearcut). `app/src/main/AndroidManifest.xml` tar bort
  `TransportBackendDiscovery` (`tools:node="remove"`), så ingen uppladdningsväg registreras och
  köade händelser släpps på enheten (schemaläggarens tjänst och mottagare finns kvar, körtiden
  namnger dem). `MlKitInitProvider` tas också bort: ML Kit startas först när en skanner behöver det
  (`feature:scan` `engine/MlKitStartup`, `MlKitContext.initializeIfNeeded`, före `getClient` och
  före varje `InputImage`), inte vid varje processtart. `smoke.yml` kontrollerar den minifierade
  APK:ns manifest med `aapt2 dump xmltree` (varken `CctBackendFactory`, `TransportBackendDiscovery`
  eller `MlKitInitProvider`, men `MlKitComponentDiscoveryService` kvar), och röktestets skanning
  (streckkod och kvitto) visar att det fungerar. Startmätningen (`benchmark.yml`) och
  baslinjeprofilen är inte gjorda om här (det gjordes i kompletteringen, se "Prestanda").
- **Integritetstexterna** (Om, Behörigheter, introduktionen) nämner Open Food Facts (bara koden)
  och den valda AI-tjänsten (bara fotot, med egen nyckel); Behörigheter har en rad för kameran
  (`PermissionsUiState.cameraAllowed`, `SystemSetting.cameraAllowed`, ingen rad utan kamera). Med
  en egen bas-URL namnger AI-sidan och foto av kylen värden (`customHostOf`).
- **Skannrarna:** valda bilder avkodas nedskalade utanför huvudtråden (`engine/ScanImages`:
  `ImageDecoder` med målstorlek, 2 560 px för kvitton och 1 600 px för streckkoder; ett taget
  kvittofoto kopieras ur `ImageProxy` och avkodas med `inSampleSize`), `OutOfMemoryError` fångas.
  Kvittots läsning och kylfotots skalning körs i ViewModel (`ReceiptScanAction.ReadPage`,
  `FridgeScanAction.Prepare`; `Shown` släpper ett "läser" som en återskapad aktivitet tappat), och
  `ReceiptTextEngine` ägs av ViewModel. Foto av kylen binder kameran också medan fotot tas
  (`FridgeScanUiState.cameraWanted`; förut avbröts varje kamerafoto med `ERROR_CAMERA_CLOSED`).
  Kvittots och kylfotots problem sägs i en snackbar och rullas fram. Kamerarutan rullar och tappar
  hjältebilden under 300 dp. Ficklampan följer `controller.torchState`. Matchningsväljaren gömmer
  de fästa knapparna medan den är öppen.
- **Hemma:** på surfplatta rullar Kan laga nus rubrikdel undan ovanför kolumnerna (`HeaderFirst`,
  en `NestedScrollConnection`; kolumnerna är sidans höjd). Varans sida och Basvaror i ett lågt
  fönster (under 480 dp, `PantryCompactHeight`): bara "Spara" fäst, "Ta bort varan" i formuläret,
  "Inte nu" bort, och med tangentbordet uppe kliver raden undan (`PantryEntryLayout`/`StaplesLayout`
  med `keyboardOpen`, för testerna). På telefon är varje vara och varje rad i "Har hemma" ett eget
  lazy-objekt (`PantryCardRow` ritar kortet per rad), surfplattans kolumner har kvar ett kort per
  plats.
- **Handla:** Packa upp-kortet står sist i listan (efter Avbockat) och har "Inte nu", som döljer det
  för dagen på enheten (`UnpackPromptDismissals`, minnet: efter en omstart kan det komma tillbaka
  samma dag) utan att något markeras som uppackat. **Idag:** Kan laga nu visar bara Har allt när
  det finns, annars Saknar 1.
- **Drycker:** borttagen koppling har "Ångra" (`RecipePairingsEffect.Removed`, `PairingLink`;
  outboxen tar ut en kö-borttagning mot tillägget). Dryckesförslaget säger namnet på drycken som
  öppnas (`DrinkSuggestionState.drinkName`) och en väntande dryck i Passar med säger "Väntar på att
  skickas". Ny dryck tar bort kamerans original i `cache/drink-camera` (avbruten, ersatt, borttagen,
  sparad, och det som blivit kvar när sidan öppnas; `DrinkCameraFiles`, bara inom katalogen) och
  behåller bildväljarens läsrätt (`takePersistableUriPermission`) tills drycken sparats, så att ett
  formulär efter processdöd har kvar fotot.
- **`:core:sync` (litet block):** dryckesindexet byggs på `Dispatchers.Default` och utkasten läses en
  gång (`observeDrinkIndexAndDrafts`). Indexet delades inte mellan läsare här; kompletteringen
  delar det per konto utan att en läsare efter en skrivning missar den (`SharedDrinkIndex`, se
  "Komplettering av Fas S").
- **Referensbilder** (Screenshots-körning 41043360492 på grenen, bara dessa togs):
  - nya: `pantry/tablet_make_now_font2_light_sv`, `phone_landscape_pantry_entry_light_sv`,
    `phone_landscape_pantry_entry_keyboard_dark`, `phone_landscape_staples_light_sv`;
    `scan/phone_scan_barcode_camera_font2_light_sv`, `phone_landscape_scan_barcode_camera_font2_light`,
    `phone_scan_receipt_camera_denied_font2_dark_sv`, `phone_landscape_scan_barcode_picker_light_sv`;
    `mealplan/tablet_week_drinks_light_sv`, `tablet_portrait_week_drinks_dark_sv` (en falsk
    dryckesplats, `FakeDrinkSuggestion`);
  - avsiktligt ändrade: foto av kylen (11 st: den svenska titeln "(experimentellt)", och i
    bilderna med ett problem rullas kortet fram) och `phone_scan_review_fridge_light_sv`, `phone_scan_barcode_picker_light_sv` (knapparna kliver
    undan), Passar med med en väntande dryck (5 st i `recipes/drinks`), Handlas Packa upp (3 st),
    Om (3 st), Behörigheter med kameraraden (12 st) och introduktionens välkomstsida (12 st).
  - Hemmas telefonbilder spelades in med ca 120 pixlar annorlunda kantutjämning men samma innehåll
    och togs INTE (verifieringen godtar de gamla: varorna som egna lazy-objekt ritar likadant).
<!-- /Fas S fix-ui -->

<!-- Fas S komplettering-1 -->
## Komplettering av Fas S (0.4.0, komplettering-1)

Luckor som fullständighetskontrollen hittade och som gick att rätta utan telefon eller riktig
AI-nyckel (fortfarande 0.4.0, före taggningen):

- **Ersättningar genom livsmedelsträdet** (`MissingIngredients`, plan §8.8): `FoodAvailability`
  har `parentId`, `substituteSiblings` och `substituteChildren`. Ett barn eller barnbarn
  (`substitute_children`) eller ett syskon under samma förälder (`substitute_siblings`) som finns
  i lagret (mängd > 0) eller är *har hemma* löser livsmedlet, som Tandoors `makenow`
  (`PhaseSContractTest.substituteTree`, FACTS "Fas S a"); en förälder ersätter aldrig sitt barn,
  och en rot har inga syskon. **Schema 6** (`MIGRATION_5_6`, `6.json` ur CI:s export):
  `food.parent_id`, `food.substitute_siblings` (0) och `food.substitute_children` (0); den
  hela livsmedelslistan i synkens små tabeller fyller dem (`FoodDto.toEntity`).
- **Kontraktet** (FACTS "Fas S" för 2.6.13 och 2.7.1, `EXPECTED`): `POST /api/food/` med ett namn
  som redan finns är get-or-create (201, samma livsmedel också i annan versalisering, *har hemma*
  kvar), så en basvara som en annan telefon hunnit skapa aldrig blir en dubblett; en nästlad plats
  i en post-PATCH och ett nästlat nyckelord `{id, name}` med ett annat namn **döper om** platsen
  respektive nyckelordet för hela spacet (inget nytt skapas), därför skickar appen kända nyckelord
  bara med id och platsen ur serverns senaste svar. Nya inspelningar: `food-create-existing`,
  `inventory-entry-patch-renamed-location`, `recipe-patch-keyword-other-name`.
- **Dryckesindexet delas** (`core:sync` `drink/SharedDrinkIndex`, fix-ui #24): en
  `DrinkIndex`-pipeline per konto och databas (`shareIn`, `WhileSubscribed(5 s)`, replay 1) för
  alla läsare av `DrinkRepository` (varje måltidskort i Idag och Veckan visar ett
  dryckesförslag). Varje byggt index bär räknaren för `invalidate()` det startades vid; en ny
  läsare invaliderar en gång och hoppar över äldre index, och repositoryn invaliderar efter varje
  lokal skrivning och `refresh()`. En läsare ser alltså alltid det som skrivits innan den började,
  också det synken nyss skrev (Room meddelar den delade pipelinen först en stund efter en commit);
  flera nya läsare samtidigt kostar en ombyggnad, inte en pipeline var. `DrinkRepositoryTest`:
  fem kort, en pipeline, en koppling syns direkt.
- **Ny dryck med ett oläsbart foto** (fix-ui #23): `DrinkProblem.PHOTO_UNREADABLE` när fotot inte
  går att kopiera (borttaget, behörigheten borta, ingen bild); inget sparas och Ny dryck säger
  "Fotot gick inte att läsa. Välj det igen, eller spara drycken utan foto." i en snackbar.
- **Kamerans original** (fix-ui #3/#22): `cache/drink-camera/` (`core:data`
  `files/CacheDirectories.DRINK_CAMERA`, samma konstant som `DrinkCameraFiles`) töms av "Rensa
  appdata" (`DefaultAccountRepository.clearAppData`) och när inget konto finns kvar
  (`AccountMirror` → `AndroidDrinkImageStore.deleteAll`; `DrinkCameraCleanupTest`).
- **Dryckestyperna i UI-språkets ordning** (fynd 29): `feature:recipes` `DrinkTypeLabels`
  (`ResourceDrinkTypeLabels`, Hilt) sorterar typchipsen i Drycker och Ny dryck och varje dryckes
  typer efter den **visade** etiketten (`drinkTypeLabel`) med en `Collator` för UI-språket;
  dryckerna efter namn med samma `Collator`. Med engelska: Alcohol-free, Beer, Cider, Cocktail,
  Wine. Referensbilderna med engelska typchips togs om (se nedan).
- **AI-inställningarnas felkoder** (`core:data` `ai/AiSettingsProblem`): `core:ai`,
  `FakeAiSettingsRepository` och Inställningar → AI använder samma koder
  (`tandem.ai.key-empty`, `tandem.ai.base-url-invalid` …); testet väntar sig `EMPTY`, inte den
  särskilda lagringsmappningen.
- **Idag:** `TodayPantryViewModelTest` har ett Använd upp-recept utan nedladdad detalj
  (`missingFoods == null`) som räknas under "Går ut snart" och visas i Kan laga nu.
- **Röktestet** (21 tester): Ny dryck med galleribild (`PhaseSDrinkSmokeTest`, `FakeDrinks`
  svarar `POST /api/recipe/` och `PUT /api/recipe/{id}/image/`), och Gemini och OpenAI med "Test
  the key" och ett kylfoto mot `FakeAiServices` (`PhaseSAiSmokeTest`), se "Release-röktest".
- **Referensbilder** (Screenshots-körning 41078051767 på grenen, bara dessa togs): avsiktligt
  ändrade `recipes/drinks/phone_drinks_light`, `phone_drinks_dark`, `phone_drinks_font2_light`,
  `phone_landscape_drinks_light`, `phone_drinks_no_match_light`, `tablet_drinks_dark`,
  `phone_create_drink_filled_dark`, `phone_create_drink_font2_light` och
  `phone_landscape_create_drink_light` (engelska typchips i engelsk ordning). Hemmas
  telefonbilder och `books/phone_landscape_books_light` från samma körning skilde bara i
  kantutjämning och togs inte. `DrinkShots` sorterar typerna som ViewModel gör.
- **Prestanda:** `benchmark.yml` på `main` (8600439) gav en ny baslinjeprofil (39 774 regler,
  9 479 för Tandems klasser), mätt igen på grenen med den nya profilen; siffrorna står under
  "Prestanda". Profilgeneratorn föll första gången när emulatorn dog (ingen profil skriven) och
  gick igenom vid omkörning.
- **Inte gjort (Fas 4):** den valfria notisen "X går ut i morgon – n recept" (kanalen
  Måltidspåminnelser, plan §8.8) skjuts till Fas 4 med de andra notiserna (står i ROADMAP:s Fas 4
  sedan komplettering-2).
<!-- /Fas S komplettering-1 -->

<!-- Fas S komplettering-2 -->
## Komplettering av Fas S, del 2 (0.4.0, komplettering-2)

Fullständighetskontrollens andra omgång (fortfarande 0.4.0, före taggningen), utan telefon eller
riktig AI-nyckel:

- **Tandoor-bevakningen** kördes för hand (`workflow_dispatch`) på `main` efter komplettering-1, så
  att de nya kontraktsfakta (`POST food/` med ett befintligt namn, nästlade namnbyten,
  `substituteTree`) också prövats mot 2.6.15, 2.7.2 och `latest`, inte bara 2.6.13 och 2.7.1.
- **Basvaror offline:** en basvara som lagts till utan nät (inget livsmedel än) och sedan bockats av
  markerades ändå som hemma när nästa synk skapade eller hittade livsmedlet. `DefaultStaplesRepository`
  minns nu valet i `sync_state` `pantry_staples_unmarked` (ingen schemaändring), visar det medan
  basvaran väntar, och `resolvePending` markerar bara de basvaror som fortfarande ska vara hemma.
  En avbockad basvara lämnar livsmedlet som hushållet har det: appen avmarkerar aldrig ett livsmedel
  som en annan telefon markerat, eftersom användaren bara såg basvaran. En basvara som tas bort
  medan dess livsmedel skapas läggs inte tillbaka. Test:
  `StaplesSyncTest.aStapleUnmarkedWhileItWaitsForItsFoodIsNotMarkedWhenItIsResolved` (2.6.13 och
  2.7.1).
- **AI-standardmodellerna** motiveras under "Foto av kylen och Inställningar → AI" (Tandoors testade
  modellista, den minsta per tjänst); `AiProvider` är oförändrad.
- **Notisen** "X går ut i morgon – n recept" (plan §8.8, valfri) byggs inte i 0.4.0. Den står i
  ROADMAP:s Fas 4 med de andra notiserna (en daglig WorkManager-kontroll, `POST_NOTIFICATIONS` och
  en inställning för att slå av den).
- **Instabilt test:** `SyncEngineTest.firstSyncStoresTheIndexOverviewsAndSmallTablesAndReportsProgress`
  läste `SyncRepository.status` direkt efter `run()`, men statusen härleds på en annan korutin
  (`stateIn`) och kunde fortfarande säga "kör". Testet väntar nu tills den gör det inte längre.
<!-- /Fas S komplettering-2 -->

<!-- Fas 2 inköp-data -->
## Inköpslistan – data och synk (`:core:sync`, `:core:network`, Fas 2)

Inköpsbanans datadel (funktion #9 med datadelen av #10–#14, plan 3.5, 5.7, 8.2). Allt ligger i
`core/sync/.../shopping/` och binds i `di/ShoppingModule.kt`, som ersätter appens
`TemporaryFas2ShoppingModule` och `TemporaryFas2SyncModule` (borttagna):

| Gränssnitt (`:core:data`) | Implementation |
|---|---|
| `ShoppingRepository` | `OfflineFirstShoppingRepository` |
| `SupermarketRepository` | `DefaultSupermarketRepository` (vald butik per enhet och konto i `sync_state`, nyckeln `shopping_selected_supermarket`, id i `hash`) |
| `IngredientParser` | `DefaultIngredientParser` (servern online; `core:domain` `LocalIngredientParser` offline, i demoläget, för gäster och vid serverfel) |
| `ForegroundSync` | `DefaultForegroundSync` (listan och matsedeln, se nedan) |

**Nätverk:** `TandoorApi.shopping` (`ShoppingService`: listan med `updated_after`, skapa, PATCH,
DELETE, bulk, listrecept, namngivna listor) och `TandoorApi.supermarkets` (`SupermarketService`:
butiker, gångar, gångordning, livsmedel, parsern). Skrivningarnas kropp är outboxens JSON
(`JsonObject`), så det som slagits ihop offline skickas exakt som det sparats. DTO:er i
`dto/ShoppingDtos.kt`, rader i `used-endpoints.txt` och `DtoFixturesTest` (båda versionerna).

**Offline först:** varje ändring skrivs i `shopping_entry`/`shopping_list_recipe` och köas med
`OutboxDao.enqueue` i **en** transaktion (`ShoppingDao.inTransaction`, som andra DAO:er anropas
inom; Room binder transaktionens anslutning till korutinen). Payloaderna står i
`ShoppingPayloads`: CREATE `{food:{name[,id]}, unit, amount, shopping_lists[, list_recipe,
ingredient]}`, BULK_CHECK en rad per post (batch `shopping_entry:checked=…`), PATCH för mängd,
enhet, livsmedel, listor (`shopping_lists`) och "köp senare" (`delay_until`, ångra =
`1970-01-01T00:00:00Z`), DELETE. Ett recept på listan är ett listrecept (CREATE, `mealplan` i
`refs` om måltiden också är ny) och en CREATE per vald ingrediens som `depends_on` listreceptet
med `list_recipe` i `refs`; mängderna skalas med portionerna. En ändring av ett objekt vars CREATE
väntar osänd slås ihop med den (en avbockning köas då som PATCH `{checked}`, utan tillfälligt id i
payloaden) och får `depends_on` bara när CREATE redan skickas. Gäster får `READ_ONLY` innan något
sparas; demoläget skriver bara demodatabasen.

**Avsändare** (`ShoppingOutboxHandlers.kt`, bundna med `@IntoMap`): `shopping_entry`,
`shopping_list_recipe`, `food` och `supermarket_category_relation`.
- En `checked` som slagits in i en CREATE skickas inte med den (Tandoor sätter `completed_at`
  bara när `checked` slår om); posten bockas av med ett bulkanrop direkt efter, eller med en ny
  BULK_CHECK-rad om det misslyckas (och användaren inte bockat av eller på igen).
- **PATCH och DELETE av en post kontrolleras först** mot en full läsning av listan (högst en per
  minut, `ShoppingReader.stillOnServerLocked`): en post som saknas i ett komplett svar under 1000
  rader släpps **utan anrop** (`DroppedChanges.DELETED_ELSEWHERE`). Så töms outboxen utan en enda
  404 när partnern raderat raderna (Fas 2 "Klart när"). Nya poster från egna CREATE och deltan
  räknas som kända.
- En 404 som ändå kommer (raderad mellan läsningen och sändningen, listrecept, livsmedel, gång)
  är ett väntat svar: raden är klar, posten tas bort lokalt med det som köats för den, skälet
  hamnar i `DroppedChanges.NOT_FOUND`. Den **räknas** ändå i kretsbrytaren (plan 3.5/4.1;
  kopplingsbanan tog bort `expectedNotFound`, se "Koppling" nedan), och nästa PATCH eller DELETE
  läser listan igen först (`ShoppingReader.invalidateSeen`, fix-data). Allt annat följer
  `OutboxSender`s regler (400 FAILED, 401/403/429 stoppar, säkert läge PAUSED, offline/5xx
  försöker igen).
- `POST` av en post är inte idempotent: en rad som försökts förut letar först efter en egen ny
  post med samma livsmedel, enhet och mängd, skapad efter ändringen och inte tagen av en annan
  CREATE på telefonen (`id_mapping`); en kopia som en läsning sparat under tiden räknas (se
  "Granskningsrättelser" nedan).

**Läsningar** (`ShoppingReader`, med ett lås som avsändarna också håller, så att en läsning
aldrig jämförs med en ändring som skickas samtidigt):
- Delta med `updated_after` = serverns senaste `timestamp` − 2 s (överlapp), `page_size` 200;
  var 10:e läsning (`sync_state.delta_count`), den första och vid start/inloggning
  (`SyncEngine`, `APP_START`/`FIRST_SYNC`/`ACCOUNT_CHANGED`) en full läsning.
- En post med rader i outboxen behåller sitt lokala läge tills ändringen är skickad.
- Fönsterregeln vid en full, komplett läsning (`ShoppingWindowRule`): saknade oavbockade och
  nyligen avbockade poster raderas lokalt, och deras köade ändringar släpps osända (plan 3.5);
  äldre avbockade flyttas till `shopping_history`. Listrecept som ingen post pekar på tas bort.
- Andra medlemmars ändringar (ny post, avbockning, borttagning) går till `observeChanges()`,
  aldrig vid kontots första läsning.
- **Små tabeller** (`ShoppingTables`, med motorns övriga små tabeller): namngivna listor,
  butiker med gångordning, gångar och `shopping_min_autosync_interval` (en sträng) till
  `server_account.shopping_min_autosync_seconds` (`AccountMirror` behåller värdet). Köade
  ändringar av livsmedel och gångordning läggs på igen efter omläsningen.
- `SyncEngine` kör `ShoppingSyncStep` efter de små tabellerna och före outboxen.

**Polling** (`DefaultForegroundSync.keepFresh`): en poller per mål, delad av alla som samlar och
stoppad när den sista slutar (skärmen lämnade STARTED). Listan: `ShoppingSync.refresh` (outboxen,
sedan läsningen) var `ForegroundPolling.intervalFor(golvet)` = 20 s med Tandoors "5". Matsedeln:
`MealPlanRepository.refresh()` var 60:e s. Pausar (inget anrop, `paused` säger varför) offline,
efter avvisad token, blockerad/429 (`BLOCKED`), kretsbrytare och import; säkert läge läser men
skickar inte. Aldrig i demoläget.

**Demo:** `scripts/demo-content/generate_demo_shopping.py` skriver `<språk>/shopping-list-entries.json`,
`shopping-lists.json`, `supermarkets.json` och `supermarket-categories.json` (efter
`generate_demo_content.py`); `DemoContent` läser dem och `DemoShopping` fyller demodatabasen en
gång per innehållsversion och språk, så det användaren gör i demoläget står kvar.

**Tester:** `ShoppingSyncTest` (Robolectric, en tillståndsfull Tandoor i de inspelade formerna
för **2.6.13 och 2.7.1**, `FakeShoppingTandoor`): 20 ändringar offline med skapa + bocka av samma
vara, partnern raderar 15 rader (inga 404 i serverns logg), två telefoner med `updated_after` och
fönsterregeln, bulk, köp senare, recept på listan, rensa avbockade, 404 som räknas av kretsbrytaren,
429, säkert läge, polling, gäst, konton och demo. `ShoppingOrderingTest`, `ShoppingDaoTest`
(transaktionen, frågorna, 3 → 4 med en köad "Klart!"), `ShoppingServicesTest`,
`LocalIngredientParserTest`, `DemoShoppingContentTest`.

**Kontrakt:** `ShoppingWritesContractTest` (eget steg i `contract.yml` efter Fas 2, spelar inte in
något) prövar skrivningarna exakt som outboxen skickar dem mot 2.6.13 och 2.7.1: en post med
`list_recipe` och `ingredient` hör till listreceptet, ett listrecept med `mealplan` hör till
måltiden (`?mealplan=`), PATCH av en posts livsmedel och enhet med namn (och enheten bort med
`null`), `updated_after` i den `Z`-form appen skickar, och att posterna försvinner med sitt
listrecept.
<!-- /Fas 2 inköp-data -->

<!-- Fas 2 matsedel -->
## Matsedeln – data, synk och Veckan (`:core:sync`, `:feature:mealplan`, Fas 2)

Matsedelsbanan (funktion #15 och #16, plan 3.5, 5.7, 6.2 "Veckan", 8.3). Datadelen ligger i
`core/sync/.../mealplan/` och binds i `di/MealPlanModule.kt` (repositoryt och outbox-avsändarna
för `meal_plan` och `meal_type`); appens `TemporaryFas2MealPlanModule` är borttagen.

**Datum (bara dagar, `core:domain` `MealPlanDates`):** Tandoor svarar med datum-tider i serverns
offset; dagen är datumet i svaret (`2026-10-25T00:30:00+02:00` → 25 oktober), oavsett telefonens
zon. Appen skickar **naiva** serverlokala datum-tider (`2026-10-26T00:30:00`, ingen offset): Django
läser dem i serverns zon, så en måltid stannar på sin dag även över sommartidens slut (en offset
från en annan dag hade flyttat en måltid nära midnatt till grannen). En ny måltid skickar midnatt
(Tandoor sätter måltidstypens tid, samma form som kontraktsinspelningen), en flyttad behåller sin
tid på dagen. En flytt skickar **alltid båda** datumen och behåller måltidens längd
(`PATCH {from_date}` ensam lämnar `to_date`, FACTS "Fas 2 f"); en `to_date` före `from_date`
visas som en dag. `MealPlanDatesTest` prövar inspelningarna från 2.6.13 och 2.7.1 och en server i
Europe/Stockholm över båda sommartidsskiftena.

**Fönstret (`MealPlanWindowReader`, plan 3.5):** −14..+42 dagar med `?from_date&to_date`, som
filtrerar på serverlokalt datum för `to_date`; lagrade servermåltider vars `to_date` ligger i
fönstret ersätts (`MealPlanDao.replaceWindow`), måltider med osända ändringar lämnas som
användaren lämnade dem. Samma läsning används av synkkörningens steg 4 (`SyncEngine`) och av
`MealPlanRepository.refresh()` (dra-för-att-uppdatera i Veckan och `ForegroundSync` var 60:e s
medan Veckan syns), som läser fönstret först och sedan tömmer outboxen. **Raderad någon
annanstans:** en måltid med osända rader som ett komplett svar inte längre listar fast dess
senast kända server-`to_date` (`to_raw`, för en lokalt raderad måltid DELETE-radens `to_date`)
ligger i fönstret tas bort med sina outbox-rader **utan** anrop (`MealPlanDao.deleteGone`).
Före varje PATCH och DELETE av en måltid ser avsändaren till att ett komplett fönster lästs efter
den senaste återanslutningen och inom en minut (`MealPlanWindowReader.stillOnServerLocked`,
fix-data), också när bara outbox-arbetaren kör; läsningen och avsändarna delar ett lås.

**Offline först (`OfflineFirstMealPlanRepository`):** skapa, ändra, flytta, ta bort och nya
måltidstyper skrivs i `meal_plan`/`meal_type` och köas med `OutboxDao.enqueue` i en transaktion
(`MealPlanDao.inTransaction`); negativa id från `IdRewriteDao.nextLocalId`. En måltid med en ny
måltidstyp har `refs` `{"meal_type.id": "meal_type"}` och `depends_on` på typens CREATE. Skapa +
flytta + ändra offline blir **en** POST med slutvärdena; skapa + ta bort skickar ingenting.
`observeMeal(id)` följer ett tillfälligt id över omskrivningen (`MealPlanDao.observeRow` slår upp
`id_mapping`). `ReferenceDao.replaceMealTypes` lämnar osända (negativa) måltidstyper kvar.
`meal_plan.recipe_name` (schema 4) ger namnet innan receptets översikt finns lokalt.
Gäster får `DataProblem.READ_ONLY` innan något sparas; demoläget skriver i demodatabasen och köar
inget.

**Fältjämförelse före PATCH (`MealPlanOutboxHandler`, plan 3.5):** PATCH-raden bär bara de
ändrade fälten och i `base_snapshot` samma fält som de var (datum som `yyyy-MM-dd`). Före sändning
läses måltiden (`GET /api/meal-plan/{id}/`, `MealPlan` saknar `updated_at`) och varje fält
jämförs (`MealPlanPayloads.compare`): oförändrat på servern → skickas; redan användarens värde →
utelämnas; ändrat av någon annan → **konflikt**. Övriga fält skickas aldrig, så en anteckning
eller portioner som ändrats på webben skrivs inte över. De två datumen räknas som ett fält.
Konfliktfälten väntar i en egen outbox-rad (`FAILED`, `last_error = tandem.mealplan.conflict`,
payload = användarens värden, `base_snapshot` = serverns), som `observeConflicts()` visar och
`resolveConflict` löser: "Behåll min" köar fälten igen med serverns värde som bas, "Ta deras"
skriver serverns värde lokalt. En 404 (raderad mellan läsning och sändning) är ett väntat svar
(raden är klar; den räknas i kretsbrytaren som alla 404/400). En POST som försöks igen letar först efter måltiden
på sin dag (POST är inte idempotent); en måltidstyp på namn.

**"Handla för veckan" (#16):** (kopplingsbanan gjorde om den: datumintervall, sammanslagning och
läsning från servern först, se "Koppling" nedan) `weekShoppingPreview` tar veckans måltider med recept, markerar
dem som redan har poster på den lagrade listan (`shopping_entry.meal_plan_id`) eller `shopping`
som "redan på listan" (aldrig valbara) och ger ingredienserna ur den lagrade receptdetaljen,
skalade till måltidens portioner, med "har hemma" bortvalt. `addWeekToShopping` anropar
`ShoppingRepository.addRecipe` med `mealPlanId` per måltid (inköpsbanans listrecept + poster,
kopplade till måltiden) och hoppar över måltider som redan finns på listan. Ett recept utan
lagrad detalj har inga ingredienser att välja (öppna det en gång online).

**Nätverk:** `TandoorApi.mealPlanEdits` (`MealPlanEditService`: en måltid, skapa, PATCH, DELETE,
ny måltidstyp); läsningen av fönstret är Fas 1:s `MealPlanService`. Rader i `used-endpoints.txt`
och `DtoFixturesTest` (GET/PATCH av en måltid).

### Veckan (`:feature:mealplan`)

| Route (nyckel) | ViewModel | Skärm |
|---|---|---|
| `WeekRoute` (`WeekKey`, `WeekAgendaKey`) | `WeekViewModel` (assisted, veckans måndag) | `WeekScreen` |
| `PlanMealRoute` (`PlanMealKey`) | `PlanMealViewModel` (assisted) | `PlanMealScreen` |
| `WeekShoppingRoute` (`WeekShoppingKey`) | `WeekShoppingViewModel` (assisted) | `WeekShoppingScreen` |

- **Veckan:** veckonummer och datum, föregående/nästa vecka, "Idag" utanför den här veckan,
  "5 av 7 dagar planerade". Den visade veckan hålls färsk medan skärmen syns
  (`ForegroundSync.keepFresh(MealPlan(vecka))`). Veckan och vald dag ligger i `SavedStateHandle`.
- **Layout (plan 6.5, efter fönstrets storlek):** under 600 dp en agenda (en del per dag, rullad
  så att idag står först; gästrutan och "Tom vecka" står fast ovanför dagarna); från 600 dp två
  paneler (veckans dagar med måltidernas namn bredvid den valda dagen, idag som standard; telefon
  liggande och smala fönster); veckorutnätet från 840 × 560 dp och, i ett stående fönster, från
  680 dp bredd, alltså på surfplatta i båda orienteringarna (dagar som kolumner, måltidstyper som
  rader, "+" i tomma celler; rutnätet rullar i sidled hellre än att klippa söndagen,
  docs/design/README.md, och öppnar med idag i bild; dagarnas rubriker står kvar överst).
- **Måltider:** foto, måltidstyp, namn, tid, portioner, anteckning, "på inköpslistan" och "väntar
  på att synkas". Ett tryck öppnar receptet (en måltid utan recept öppnar "Ändra"); menyn och
  TalkBacks egna åtgärder har "Laga" (dagens måltider, kokläget med måltidens portioner), "Ändra",
  "Flytta" (också lång tryckning) och "Ta bort". Ta bort och flytta visar "Ångra". En måltid med
  rader på inköpslistan frågar först ("Måltidens 6 varor på inköpslistan tas också bort"); Tandoor
  tar bort raderna med måltiden, och appen tar bort dem lokalt i samma transaktion. "Ångra"
  planerar måltiden igen och lägger tillbaka raderna som var kvar att köpa, kopplade till den nya
  måltiden. I rutnätet säger en måltid sin dag och måltidstyp till TalkBack. Flytta är ett
  bottenark med två veckors dagar, "Annat datum…" (datumväljare) och måltidstyp (dra och släpp
  kommer i Fas 3). En konflikt visas som dialogen "Ändrad på två ställen".
- **Planera måltid:** en egen sida på alla bredder (innehållet i läsbar bredd på surfplatta; på
  telefon utan flikraden, `PlanMealKey` är en `FullScreenDestination`; tangentbordet hanteras på ett
  ställe, så formuläret slutar vid tangentbordet): dag, måltidstyp (eller "Ny måltidstyp"), recept
  ur "Vill laga", "Favoriter" eller de lagrade recepten, eller bara en titel,
  portioner, anteckning och "Lägg ingredienserna på inköpslistan" (bara nya måltider med recept;
  startar som `mealplan_autoadd_shopping` och skickar `addshopping` exakt när den är ikryssad).
  "Ändra" sparar bara det som ändrats; en måltid med recept kan byta recept men inte bli "bara
  titel" (`MealPlanUpdate` kan inte ta bort ett recept).
- **Idag:** "Ikväll", resten av dagen och imorgon läser samma `meal_plan`-tabell (en lokalt
  raderad måltid försvinner direkt, en offline skapad syns med sitt tillfälliga id); "Inget
  planerat idag" har nu "Planera veckan" som byter till Veckan (inte för gäster, som får texten
  "När någon har planerat veckan …").
- **Lägen:** tom vecka, gäst (#42: inga planera-, ändra- eller flyttakontroller alls), demo
  (skalets banner, exempelveckan ur demoinnehållet), offline (statuschippet; ändringar väntar).
- **Tester:** `MealPlanDatesTest` (`:core:domain`), `MealPlanSyncTest` (`:core:sync`, en
  tillståndsfull `FakeMealPlanTandoor` i Europe/Stockholm med inspelningarnas form från både
  2.6.13 och 2.7.1: dagar från webben, sommartid, `to_date`-filtret, offline skapa/flytta/ta bort
  med tillfälliga id även för en ny måltidstyp, fältjämförelse och konflikter, raderat någon
  annanstans utan 404, synkkörningen och Idags "Ikväll", gäst, demo), `WeekViewModelTest`,
  `PlanMealViewModelTest`, `WeekShoppingViewModelTest`, `WeekScreenTest` (semantik, åtgärder,
  gäst, rutnät och två paneler, routen med ångra), `MealPlanAccessibilityTest` (ATF) och
  `MealPlanScreenshotTest`/`MealPlanPseudoLocaleScreenshotTest`
  (`feature/mealplan/src/test/screenshots/mealplan/`). Skärmarna och lägena står i `MealPlanShot`.
<!-- /Fas 2 matsedel -->

<!-- Fas 2 koppling -->
## Koppling: recept → lista, Handla för veckan, kretsbrytaren och blockerad-diagnostik (Fas 2)

Kopplingsbanan knyter ihop inköp, matsedel och recept (#12, #16, plan 4.1, 5.4, 6.2, 8.3, §10
"Kretsbrytare med 404/400-gräns, rensning av outbox före tömning, blockerad-diagnostik").

**"Lägg på inköpslistan" (#12, Stitch `l_gg_p_listan_ark`):** `:feature:shopping`
`recipe/RecipeShoppingRoute(recipeId, servings, snackbarHostState, onOpenShoppingList)` visar
knappen och arket. Features beror inte på varandra, så receptdetaljen
(`RecipeDetailRoute(shoppingAction = …)`, under ingredienserna; i surfplattans ingredienspanel) och
kokläget (`CookRoute(shoppingAction = …)`, sist på "Klart!"-sidan) har en **plats** som skalet
fyller (`RouteShellFeatures`); "Visa listan" i snackbaren byter till Handla.
- `RecipeShoppingViewModel` (assisted, recept-id; valen i `SavedStateHandle`): raderna byggs med
  `core:domain` `RecipeDisplay` i de valda portionerna (samma skalning, bråk och plural som
  receptet), bara ingredienser med livsmedel (Tandoor kräver `food`). `food_onhand` → inte
  ikryssad och märkt "Finns hemma"; "Markera alla" och "Bara det som saknas"; listval bland
  Tandoors namngivna listor. "Lägg till" = `ShoppingRepository.addRecipe` (ett listrecept med de
  valda raderna, offline via outboxen, inköpsbanans kod). Receptets egna rader på listan
  (`ShoppingRecipeLabel.recipeId`, inte en måltids) räknas, och "Ta bort från listan" anropar
  `removeListRecipe` per listrecept (Tandoor tar bort raderna med det; radernas köade ändringar
  rensas först). Gäster ser ingen knapp och ViewModel skriver inget; ett recept utan lagrad detalj
  har ingen knapp.
- Listan visar receptet på varje rad (inköpsbanan); ändringsarket har nu "Ta bort … från listan
  (n varor)" (`ShoppingAction.RemoveEditedRecipe`).

**"Handla för veckan" (#16, Stitch `handla_f_r_veckan`):**
- `MealPlanRepository.weekShoppingPreview(from, to)` (den gamla `weekShoppingPreview(start)` är
  en standardmetod för sju dagar). **Online läses matsedeln och listan först**
  (`MealPlanSync.refresh` och `ShoppingRepository.refresh`, som också tömmer outboxen), så rader
  som servern eller en annan telefon lagt dit för en måltid syns. En måltid är "redan på listan"
  när servern säger `shopping` **eller** en lagrad rad eller ett listrecept pekar på den
  (`MealPlanDao.getMealIdsOnShoppingList` läser nu både `shopping_entry` och
  `shopping_list_recipe`). Ingredienserna bär livsmedel och gång; "har hemma" kommer ur
  livsmedelstabellen (nyare än receptet).
- **Utan dubbletter, inställningen på eller av:** Tandoor gör inget själv för
  `mealplan_autoadd_shopping` via API:t (FACTS "Fas 2"), men webben lägger till när den är på.
  Av: appen lägger till, ett listrecept med `mealplan` per måltid; nästa förhandsvisning (på
  samma eller en annan telefon) ser dem som på listan. På: serverns rader markerar måltiden. En
  måltid som planeras i appen med "Lägg på listan" (`addshopping`) räknas som på listan **direkt**
  (lokalt `meal_plan.shopping`, också offline innan servern svarat), så appen lägger aldrig till
  den en gång till. I demoläget lägger appen själv på ingredienserna (utan "har hemma") när
  rutan är ikryssad.
- Sammanslagningen är ren (`core:domain` `WeekShoppingMerge`): samma livsmedel och enhet (utan
  skillnad på stora/små bokstäver) blir en rad med summerad mängd (`WeekShoppingLine`/`Part`),
  olika enheter står var för sig (Tandoor räknar inte om), en rad är "har hemma" om något av
  dess livsmedel är det. Valet går tillbaka till måltiderna (`selection`): raderna läggs per
  måltid, så att ta bort en måltid tar bort just dess rader.
- `WeekShoppingViewModel` (datumintervall, uteslutna måltider och omvalda rader i
  `SavedStateHandle`; gångarnas namn ur `SupermarketRepository`): dagarna (`DateRangePicker`),
  antal att köpa och hemma, "Bara det som saknas (n)" / "Alla råvaror (n)", måltiderna som chips
  (en måltid på listan är markerad och går inte att välja), raderna per gång ("Summerad" när
  flera måltider bidrar: "5 dl totalt (3 dl Svamppasta + 2 dl Fisksoppa)"), "Finns redan
  hemma?" sist. Från 840 dp står måltiderna i en egen kolumn bredvid raderna.

**Kretsbrytaren för Fas 2-skrivningar (plan 3.5, 4.1):** `RemoteCaller` räknar nu **varje**
404 och 400, också en 404 som en avsändare behandlar som klar (inköpsbanans `expectedNotFound`
är borttagen; planen säger att de räknas, och varje sådan rad i proxyns logg räknas av
CrowdSecs `http-probing`). Fem inom 100 s pausar bakgrundsanropen (alla outbox-avsändare) i 5
minuter; resten av outboxen väntar och kontrolleras mot listan igen före sändning. Rensningen
före tömning är avsändarnas kontroll mot en full läsning (inköp), fönsterläsningen (matsedel) och
`removeListRecipe`/`clearChecked`, som tar bort radernas köade ändringar innan listan töms.

**Blockerad-diagnostik (Mer → Diagnostik):** `DiagnosticsSnapshot.syncHealth` (`core:model`
`SyncHealth`, `OutboxSummary`, `OutboxKind`, `OutboxProblem`) byggs av `core:sync`
`OutboxHealth` ur det aktiva kontots outbox, synkstatusens paus och `SyncGuard`s tillstånd:
blockerad eller inte (och till när: 403 utan JSON, 429, kretsbrytaren), 404/400 i kretsbrytarens
fönster ("n av 5"), och per slag av ändring väntande, nekade (FAILED) och senaste felet ur radens
stabila felkod (kretsbrytaren har nu en egen: `circuit-breaker`). Gruppen "Synk och väntande
ändringar" visas bara med ett riktigt konto. Loggexporten har samma uppgifter
("Kind SHOPPING_ENTRY: waiting …", "Paused until", "404/400 in the breaker window"). Exporten av
väntande ändringar (återställningsskärmen, Konton) tar med Fas 2-typerna som vanliga rader och nu
också tillfälligt `localId`, `refs` och `dependsOn`.

**Tester:** `WeekShoppingMergeTest` (`:core:domain`); `WeekShoppingSyncTest` (`:core:sync`, en
tillståndsfull matsedel **och** lista i 2.6.13:s och 2.7.1:s inspelade former, `addshopping` lägger
rader som servern): av (appen lägger till en gång, inte igen, inte från en annan telefon), på
(serverns rader med och utan `shopping`), en måltid planerad med "Lägg på listan" offline;
`ShoppingSyncTest` (fem 404 öppnar kretsbrytaren, resten kontrolleras igen),
`SettingsAndDiagnosticsTest` (blockerad per slag, exporten med Fas 2-typerna);
`RecipeShoppingViewModelTest`, `RecipeShoppingScreenTest`, `WeekShoppingViewModelTest`,
`WeekScreenTest`; ATF i `ShoppingAccessibilityTest`, `MealPlanAccessibilityTest` och
`SettingsAccessibilityTest`; skärmbilder `phone_recipe_shopping_*`, `*_week_shopping_*` och
`settings_*_diagnostics_*` (inklusive `diagnostics_blocked_*`).
<!-- /Fas 2 koppling -->

<!-- Fas 2 integration -->
## Integration av Fas 2 (0.3.0)

- **Inga tillfälliga bindningar kvar:** `TemporaryFas2Module.kt` är borttagen och alla
  gränssnitt i Fas 2 binds av `:core:sync` (`ShoppingModule`, `MealPlanModule`, `BookModule`,
  `AccountModule`). Fas 0:s `PlaceholderTab` och dess strängar är borta; Handla och Veckan visar
  sina skärmar, och skalets tester ritar `TabStub` (testkod).
- **Idag:** raden "Favoriter" (hushållets favoriter, `TodayBooksState.favorites`, Visa alla →
  `FavoritesKey`) efter "Vill laga", och "Handla" på Ikväll-kortet (plan 6.2): `TodayRoute`s
  plats `tonightShoppingAction` fylls av skalet med `RecipeShoppingRoute` för receptet och de
  planerade portionerna, aldrig för en gäst. `ShellFeatures.Today` fick `onOpenFavorites` och
  `onOpenShoppingList`.
- **Offline en kort stund:** `ShoppingReader.stillOnServerLocked` litar bara på en full läsning
  som är under en minut gammal **och** gjordes efter den senaste återanslutningen
  (`NetworkStatus.reconnections`, som `ConnectivityMonitor` räknar upp vid offline → online).
  Annars kunde en PATCH eller DELETE av en rad som partnern raderat medan telefonen var offline i
  mindre än en minut få 404.
- **`shopping_auto_sync`:** pollingen av listan följer användarens egen inställning: intervallet
  är max(20 s, serverns golv, användarens värde), och 0 (webbens "av") stänger av pollingen
  (dra-för-att-uppdatera och bakgrundssynken läser fortfarande listan).
- **"+ Vara"-knappen** (ExtendedFloatingActionButton) nådde tillgänglighetsträdet utan namn på
  enheten (röktestets fönsterdump); etiketten sätts nu som `contentDescription`.
- **Release-röktestet** täcker Fas 2:s "Klart när", se "Release-röktest".
- **Kvar (avsiktligt eller utanför fasen):** `id_mapping` rensas aldrig (grundens beslut); en
  anteckning per vara finns inte (Tandoor saknar fältet); `MealPlanUpdate` kan inte ta bort ett
  recept från en måltid; ark (`ModalBottomSheet`) prövas i skärmbilder och ATF bara som innehåll;
  svepgester på listraderna har inget automatiskt gesttest (röktestet trycker och långtrycker);
  att lägga till ett konto när ett annat är inloggat synkar två gånger i rad (ofarligt); att
  ta bort ett konto tömmer den gemensamma bildcachen (beslut B14); kontobyte och tillägg av
  konto har inget scenario i röktestet (Robolectric- och enhetstester); ingen CrowdSec-provning
  (kräver den riktiga servern) och ingen prövning med två fysiska telefoner (röktestet spelar
  partnern på den falska servern).
<!-- /Fas 2 integration -->

<!-- Fas 2 fix-data -->
## Granskningsrättelser i data och synk (0.3.0, fix-data)

Granskningen av Fas 2 hittade fall där outboxen kunde fastna, skicka dubbletter eller skriva
över andras ändringar. Rättat i `:core:database` och `:core:sync`, ingen schemaändring:

- **Avbrutna CREATE tar med sina lokala rader** (`OutboxDao.deleteWithDependents`): när en CREATE
  tas bort (en DELETE av något som aldrig nått servern) raderas också de lokala raderna (utan
  server-id) för varje CREATE som följer med, per entitet (`deleteUnsentObjects`). En osänd måltid
  som tas bort efter "Handla för veckan" lämnar alltså inga rader på listan. `MealPlanRepository.delete`
  tar dessutom bort måltidens listrecept och poster direkt (`removeShoppingOf`): de som nått
  servern utan anrop (Tandoor tar bort dem med måltiden, FACTS "Fas 2 f"), de andra med sina CREATE.
- **En rad som aldrig kan skickas stoppar inget:** en referens till ett tillfälligt id vars CREATE
  är borta, eller en ändring av ett offline-skapat objekt utan server-id, mapping och CREATE, släpps
  med sin lokala rad (`DroppedChanges.ORPHAN`) i stället för `RETRY`/`STOPPED`. Repositorierna köar
  inget för en sådan rad, och en full läsning av listan tar bort lokala rader utan CREATE
  (`ShoppingDao.deleteOrphanEntries/-ListRecipes`, rester från äldre byggen).
- **Sammanslagning** (`OutboxMerge`): payloads slås ihop på toppnivå (ett nytt `food`/`unit`
  ersätter hela objektet, så inget gammalt id följer med ett nytt namn); PATCH in i PATCH slår ihop
  `base_snapshot` (första värdet vinner, nya fält läggs till) så fältjämförelsen ser varje fälts
  startvärde; en CREATE som **försökts förut** (`attempts > 0`) tar inte emot fler ändringar och
  tas inte bort av en DELETE: ändringarna blir egna rader med `depends_on` på den och skickas med
  server-id efteråt (DELETE tar då bort serverns kopia).
- **Förlorade svar:** `findLostCreate` (post, listrecept, måltid, bok) utesluter bara server-id som
  en annan CREATE på telefonen redan tagit (`id_mapping`), så en kopia som en läsning sparat är
  kandidaten (`completeCreate` tar bort kopian). Posten måste dessutom vara skapad efter ändringen
  (minus klocktoleransen). Listreceptets CREATE letar nu också (`GET /api/shopping-list-recipe/`).
  Avsändarens anrop och bokföringen av svaret körs `NonCancellable`.
- **Kontroll före sändning:** listrecept (PATCH/DELETE) mot en färsk full läsning och, när ingen
  post pekar på det, listan av listrecept; måltider mot fönstret (se Matsedeln). Efter en 404
  läses listan/fönstret om före nästa rad, så en skur raderingar kostar en 404.
- **Lås:** `MealPlanWindowReader.lock` och `BookSync.lock` delas med respektive avsändare (som
  `ShoppingReader.lock`), så en läsning som byggdes före ett svar på en CREATE aldrig tar bort den
  nya måltiden, favoriten eller bokposten. Låsordning: `OutboxSender`s mutex, sedan läsarens lås.
- **Konflikter:** när en del av en måltids PATCH är en konflikt smalnas raden av till fälten som
  skickas i samma transaktion som konfliktraden skrivs, så ett nytt försök aldrig ger en andra
  konflikt.
- **Ordning:** `OutboxDao.READY` jämför bara rader av samma slag (loggar med loggar, ändringar med
  ändringar): en FAILED "Vill laga"-rad håller aldrig tillbaka receptets "Klart!" eller visningar.
- **Gäster och nekade skrivningar:** se Gästläget ovan; `RemoteCaller.write` (`confirmForbidden`)
  provar token efter en JSON-403 och ger `SyncGuard.FORBIDDEN_ERROR` (räknas som klientfel),
  `OutboxSender` märker raden FAILED (`tandem.sync.forbidden`), läser rollen igen och avslutar
  tömningen. Visnings- och kokloggar behåller den vanliga 403-regeln (en gäst når dem aldrig,
  och en avvisad token ska fortfarande leda till "Logga in igen").
- **Gångar:** köade `food`-ändringar läggs på posterna efter varje läsning av listan
  (`ShoppingTables.reapplyQueuedFoods`), och en skickad gångändring skrivs på posterna igen.
- **Rensa** (`ShoppingRepository.clearChecked(ids)`) tar bara bort de avbockade rader skärmen
  visar och räknar (den valda namngivna listan).
- **Hushåll** (plan 6.2, 8.6): `SpacePermissions.householdMissing` är sant när rollen lästs,
  användaren inte har något hushåll och den kontrollerade servern saknar avslutad
  hushållsinställning (ingen `ServerFeature.HOUSEHOLDS`, alltså `household_setup_completed`
  falskt). Handla, Veckan och Mer:s kontokort visar då `core:ui` `HouseholdMissingCard`; aldrig i
  demoläget. "Delad med: …" på listan och matsedeln kom med kompletteringen (se nedan).
- **Inköpsinställningar** (plan 6.2 "Har hemma-effekten"): Mer → Synk och lagring har gruppen
  "Inköpslistan i Tandoor" (`ShoppingServerSettings`, bara visning): `shopping_add_onhand`,
  `mealplan_autoexclude_onhand`, `mealplan_autoadd_shopping` och listans uppdateringstakt
  (`shopping_auto_sync`, 0 = av), var och en med vad den gör och att den ändras på webben.
- **Tester:** `OutboxPhase2Test`, `OutboxDaoTest`, `ShoppingSyncTest`, `MealPlanSyncTest`,
  `WeekShoppingSyncTest` och `RecipeBookRepositoryTest` har ett fall per rättelse (förlorade svar
  med 503 efter att servern sparat, raderingar på båda sidor, lås med en grind i den falska
  servern, gäst och nekad skrivning). `DtoFixturesTest` hoppar inte längre över `fas2/`-inspelningar
  utan väg: varje har en väg eller ett skäl i `notModelled`.
<!-- /Fas 2 fix-data -->

<!-- Fas 2 komplettering-1 -->
## Komplettering före 0.3.0 (komplettering-1)

Luckor som fullständighetskontrollen hittade, utan schemaändring:

- **"Delad med: …"** (plan 8.6) överst i Handla och Veckan (`core:ui` `SharedWithRow`, en rad,
  en nod för TalkBack; inget när ingen annan är känd). `SpacePermissions.sharedWith` byggs av
  `core:domain` `HouseholdMembers`: Tandoor visar andras listrader och måltider bara inom
  hushållet, men bara en admin kan lista hushållet (FACTS "Fas 2 h"). `core:sync`
  `HouseholdMembersSync` läser därför med de små tabellerna (i `BookSyncStep.run`, en begäran):
  för en admin `GET /api/user-space/` (hushållets medlemmar), för andra `GET /api/user/`
  (spacets namn), och sparar svaret som JSON i `sync_state` (`household_members`, `hash`), så
  det finns offline. Andra medlemmar = adminlistan plus de som skapat lagrade rader
  (`ShoppingDao.observeCreators`, med namn) och måltider (`MealPlanDao.observeCreatorIds`).
  Utan hushåll läses inget och raden töms. I demoläget: demolistans "Alex".
  `HouseholdMembersContractTest` (eget steg i contract.yml) spelar in `fas2/user-space-list-*`
  och `fas2/user-list-member` för 2.6.13 och 2.7.1.
- **"Finns redan hemma?"** i receptarket och Handla för veckan har en mening om vad som gör ett
  livsmedel "har hemma" (`shopping_add_onhand`) och att Tandoor själv hoppar över dem
  (`mealplan_autoexclude_onhand`), med hänvisning till Mer → Synk och lagring.
- **Uppdateringstakten** under Synk och lagring räknas som pollningen:
  `ForegroundPolling.intervalFor(serverns minimum, användarens shopping_auto_sync)`, där
  minimum kommer från `PreferencesRepository.observeShoppingMinAutoSyncSeconds()`
  (`server_account.shopping_min_autosync_seconds`, ny standardmetod i `:core:data`).
- **"Ångra"** efter "Rensa" (de rensade raderna läggs tillbaka avbockade, som nya rader utan
  receptetikett) och efter "Ta bort från matsedeln" på måltidens egen sida: sidan stänger och
  lämnar måltiden till veckoagendan (`feature:mealplan` `RemovedMeals`, en åt gången), som visar
  samma snackbar som när måltiden tas bort i agendan och vid "Ångra" planerar den igen och
  lägger tillbaka raderna som var kvar att köpa med `addRecipe(mealPlanId)`.
- **Kretsbrytaren via listan:** `ShoppingReviewSyncTest` har ett fall där fem olika rader (tre
  404 och två 400 på rader servern fortfarande listar) inom 100 s pausar outboxen; efter pausen
  kontrolleras resten mot en ny fullläsning (en rad som partnern raderat släpps utan anrop, den
  andra skickas, 400-raderna står kvar som FAILED).
- **Receptets inköpsark:** "Lägg till n varor i inköpslistan" och "Avbryt" står fast under de
  rullande raderna (`RecipeShoppingSheetLayout`). Förut låg knappen sist i det rullande innehållet,
  så med nio ingredienser hamnade den under kanten på en telefon: man fick rulla förbi alla rader,
  och röktestet hittade ingen nod för den (Compose utelämnar helt avskurna noder).
- **Release-röktestet** har kontobyte med två servrar, receptets inköpsark
  (`Phase2AccountsSmokeTest`) och Veckans flyttark (se Release-röktest).
- **Tester:** `HouseholdMembersTest` (`:core:domain`), `SpacePermissionsTest` (admin, medlem,
  misslyckad läsning, utan hushåll, demo), `SettingsViewModelTest`
  (`theShownPollingIntervalFollowsTheServersMinimum`), `ShoppingViewModelTest`,
  `WeekViewModelTest`, `PlanMealViewModelTest`, `RecipeShoppingScreenTest`, `WeekScreenTest`,
  ATF och nya referensbilder (`*_shopping_shared_*`, `*_week_shared_*`,
  `phone_week_shopping_at_home_light_sv`, och de omtagna `recipe_shopping_*` och
  `*week_shopping*` där "Finns redan hemma?" syns; nya `phone_recipe_shopping_pinned_light` och
  `phone_landscape_recipe_shopping_pinned_dark` med den fasta knappen).
<!-- /Fas 2 komplettering-1 -->

<!-- Fas 1b koklogg -->
### Koklogg ("Klart!", `:core:sync` + `:core:database`)

`OfflineFirstCookLogRepository` (bunden i `SyncModule`; `TemporaryFas1bCookLogModule` är
borttagen) implementerar `CookLogRepository` offline först (plan 5.3/5.7, funktion #8):

- **Lokalt direkt:** `logCooked` skriver i en transaktion (`CookLogDao.logLocally`) en
  `cook_log`-post (PENDING, negativt `local_id`), en outbox-rad `COOK_LOG` (`entity = recipe`,
  `server_id` = recept-id, kroppen till `POST /api/cook-log/` `{recipe, servings, rating,
  comment, created_at}` utan null-fält) och receptets statistik; sedan schemaläggs
  `SyncOutboxWorker`. `created_at` är när "Klart!" trycktes, i hela sekunder (`TandoorDates.format`),
  så en post som skickas dagar senare behåller sitt datum (bakåtdatering fungerar, FACTS "Fas 1 f").
- **Statistiken** ("antal gånger", "senast lagad", eget betyg för sortering, filter och stjärnor)
  räknas på ett ställe, `CookStatistics` (`:core:database`), samma avrundning som 0.1.0 och
  servern (eget snitt, halvt uppåt). Räknas: SYNCED (serverns lista), SENT (skickad efter att
  listan begärdes) och PENDING. Synkens kokloggssteg ersätter serverns del av `cook_log` med den
  kompletta listan och räknar om alla recept i en transaktion (`CookLogDao.reconcile`); en skickad
  post har serverns id, så listans kopia ersätter den och inget räknas två gånger. En
  detaljhämtning skriver serverns betyg; har receptet osända poster räknas de in igen
  (`reapplyUnsent`). Före den första kompletta listan efter uppdateringen från 0.1.0 är tabellen
  tom (`isComplete` falsk): då lägger "Klart!" bara till (+1, senare datum, betyg om inget fanns)
  och synken hämtar kokloggen i nästa körning oavsett intervall.
- **Skicka (`OutboxSender`):** 201 gör posten till serverns (SENT, id från svaret) och tar bort
  outbox-raden i samma transaktion. Recept som inte längre finns lagrat → DROPPED
  (`recipe_gone`) utan anrop; 404 → DROPPED (`not_found`); 400 på fältet `recipe` ("Invalid pk",
  så svarar Tandoor 2.6 för ett raderat recept) → DROPPED (`recipe_unknown`); receptet borttaget ur indexet →
  outbox-raden försvinner med receptet och posten blir DROPPED (`recipe_deleted`); 400 → posten
  och outbox-raden FAILED (finns kvar i "Väntande ändringar" och exporten, försöks inte igen
  automatiskt). 401/403, 429 och kretsbrytaren pausar som för VIEW_LOG (posten räknas fortfarande),
  säkert läge sätter raden i PAUSED. `POST /api/cook-log/` är inte idempotent: en rad som försökts
  förut slår först upp `GET /api/cook-log/?recipe=` och letar efter egen post med samma
  `created_at`, så ett svar som tappades vid timeout aldrig blir en dubblett.
- **Demoläge:** posten hamnar bara i demodatabasen, köas aldrig och räknas direkt (demons kokhistorik
  ligger i `cook_log` via `DemoSeeder`; demodetaljernas betyg står kvar utom för recept som fått betyg
  i demoläget). "Återställ demodata" tömmer demodatabasen, posterna med.
- **Konto:** raderna har kontots id; utloggning tar bort dem (`AccountDao.deleteAccountData`), "Logga
  in igen" som samma användare och space skickar dem. `observePendingCount()` = kontots
  `COOK_LOG`-rader i outboxen (0 i demoläget). Återställningsskärmens export
  (`RoomPendingChangesExporter`) tar med dem som alla outbox-rader.
- **Tester:** `CookLogDaoTest` (`:core:database`: inkrementellt före första listan, omräkning,
  SENT/listan utan dubbelräkning, DROPPED/FAILED, indexradering, demoregler, avrundning),
  `TandemMigrationTest` (1 → 2), `AccountIsolationTest`, `OutboxDaoTest` och `CookLogRepositoryTest`
  (`:core:sync`, HTTPS-MockWebServer med `cook-log-create*.json`: offline → online med bevarat
  datum, synkens avstämning, detaljhämtning, 404, 400 på `recipe`, 404-storm, 400 + export, 429, 403 + ny
  inloggning, tappat svar, säkert läge, demo, konton). Kontraktstestet `cookLogBackdatedAsTheAppSends`
  kontrollerar att Tandoor tar emot och lämnar tillbaka appens exakta kropp med `created_at` bakåt i
  tiden, listar den med samma tidpunkt och författare och svarar 400 på `recipe` för ett raderat
  recept (2.6.13 och 2.7.1 vid push, hela matrisen nattligen).
<!-- /Fas 1b koklogg -->

<!-- Fas 1b timer -->
## Enhetstestet 2026-11-14: larmen (`:core:timer`, `:core:model`, `:feature:cook`, `:feature:shell`, bana larm)

Enhetstestet på en Samsung Galaxy S21 FE (Android 16, One UI, svenska) hittade tre fel i larmen
(B5, B9, B14) och en felaktig förväntan i testlistan (T2). "Klart när" står i "Fas 5 – läge".
Inget Room-schema och inga kanaler ändrades.

- **B5, larmkanalen under "hög":** helskärmslarm och heads-up kräver kanalens nivå "hög" (4).
  Väljer man Tyst (2) och sedan Larm igen i kanalens inställningar ger Samsung nivån "standard"
  (3) med ljud: larmet låter men skärmen tänds inte. Ny `TimerCapabilities.alarmChannelPopsUp`
  (sist i konstruktorn med standardvärdet `true`, så andra anropare kompilerar) läses av
  `AndroidTimerSystem.channelPopsUp` (nivå ≥ hög, eller kanalen finns inte än);
  `channelAudible` är den gamla ljudregeln. `alarmMayStayHidden` = notiser på, kanalen låter men
  når inte "hög". Den ger en egen varning, `SilentAlarmCause.ALARM_NO_POP_UP` i kokläget (samma
  plats och knapp som den tystade kanalen: `ACTION_CHANNEL_NOTIFICATION_SETTINGS` för
  `timer_alarm`; banan kokvy äger layouten), en rad i Mer → Kokläge och timers och "Inte
  tillåtet" på raden "Larmljud för timers" i Behörigheter. Texterna nämner "Visa som
  popup-fönster", eftersom Larm igen bara ger tillbaka ljudet; den tystade kanalens text nämner
  det också, så att båda fixas i ett svep. Ringtjänsten spelar fortfarande ljudet själv bara när
  kanalen inte låter (`alarmNotificationAudible` oförändrad), så nivå 3 ger aldrig dubbelt ljud.
  Diagnostiken har raden "Alarm channel pops up".
- **B9, larmet bara fyra sekunder med olåst telefon:** popup-stilen "Kort" (Samsung,
  `DISABLE_HEADS_UP`) är telefonens inställning, men Stopp krävde sedan tre tryck eftersom larmet
  låg i en grupp: larmen hade gruppen `ALARM_GROUP` utan sammanfattning, och Android 16 samlar en
  grupp utan sammanfattning, liksom appens ogrupperade notiser i samma del av skuggan
  ("AlertingSection"/"SilentSection"), i en automatisk grupp. Nu har ett **ringande** larm ingen
  grupp (bara de tysta "Ringde 18:45" behåller `ALARM_GROUP`), och ringtjänstens notis ligger på
  `timer_ongoing` med låg prioritet, alltså i den tysta delen och aldrig ihop med larmet. Larmet
  är kategori alarm, pågående, `PRIORITY_MAX`, `FLAG_INSISTENT` och larmar själv
  (`GROUP_ALERT_ALL`), så det står först i skuggan, där Android visar den första notisen utfälld
  med "+1 min" och "Stopp". Fullskärmen används bara som förut (låst skärm, sideload). Texten i
  Behörigheter säger hur popup-stilen ändras (Inställningar → Aviseringar → Popup-stil →
  "Detaljerad"). Robolectric: `DefaultTimerControllerTest.aRingingAlarmStandsOnItsOwnAboveTheServiceNotification`
  och `aQuietNoticeKeepsTheAlarmsGroupButARingingAlarmDoesNot`.
- **B14, ljust navigeringsfält under larmskärmen:** `TandemTimer.Alarm` ärvde
  `Theme.DeviceDefault`, som One UI ritar ljust när appen har ljust tema. Nu
  `Theme.Material.NoActionBar` (mörk oavsett tema och nattläge) med mörka fält (färg före
  Android 15, inga ljusa ikoner och ingen kontrastslöja efter), och `ring/AlarmSystemBars` sätter
  samma utseende på fönstret. `ring/AlarmScreenTest` kontrollerar tema och fönster i appens ljusa
  och mörka tema och tar referensbilder (`core/timer/src/test/screenshots/timer/devicetest_alarm_screen_*`;
  `:core:timer` har nu `tandem.android.roborazzi`). Robolectric ritar inga systemfält, så bilderna
  visar skärmens innehåll och testet fälten.
- **T2:** se "Timers" → "Nedräkningen": på Samsung syns ingen Live Update (egen nedräkningsvy),
  och testlistans punkt 15 gäller bara Android 16 från andra tillverkare. Processdöden är
  verifierad på telefonen (samma avsnitt).

**Behöver enhet (ägaren):** Tyst → Larm på Samsung ger varningen och knappen öppnar kanalen;
med popup-fönster på igen försvinner den. Olåst telefon med popup-stilen "Kort": larmet står först
i skuggan med Stopp synligt efter ett drag nedåt. Larmskärmen med appens ljusa tema och
tre-knappsnavigering.

## Timers (`:core:timer`, Fas 1b)

Den riktiga `TimerController` (plan 8.1, funktion #6/#7) är `engine/DefaultTimerController`,
bunden i `di/TimerModule.kt` (grundens `TemporaryFas1bTimerModule` är borttagen). Features når den
bara via `core:data`.

- **Ett lås, en sanning:** varje ändring körs under en mutex: läs filen en gång, ändra med
  `CookTimer`s övergångar, **spara först**, publicera `timers`, och ställ sedan in systemet
  (larm, notiser, ringtjänst). En process som dödas direkt efter en ändring hittar den på disk.
- **Lagring – DataStore, inte Room:** högst 8 små poster som alltid läses och skrivs som helhet
  och som en mottagare måste kunna läsa snabbt efter omstart. En typad DataStore-fil
  (`files/datastore/cook_timers.json`, JSON med stabila `@SerialName`, okända nycklar ignoreras,
  en oläsbar fil ersätts med en tom) ger atomiska skrivningar utan databasschema: ingen
  Room-migrering i `core:database` som krockar med andra banors versionsnummer, och timers hör
  till enheten, inte till ett konto (inget för `deleteAccountData` att städa).
- **Larm (`alarm/AndroidAlarmScheduler`):** en löpande timer har ett larm vid `endsAt`. Med
  exakta larm `setAlarmClock` (skjuts aldrig upp av Doze, får starta ringtjänsten från
  bakgrunden och visar timern i systemets klock-UI; `setExactAndAllowWhileIdle` är
  kvoterad i Doze, så två timers nära varandra kunde ringa sent). Utan (play utan
  `SCHEDULE_EXACT_ALARM`) `setAndAllowWhileIdle`, och `TimerCapabilities.alarmMayBeLate` låter
  UI:t varna. En ringande timer har ett eget "tysta"-larm vid `endsAt + 5 min`.
- **När det ringer:** alla förfallna timers blir RINGING. En timer som ringer mer än en minut sent
  (telefonen var av, inexakt larm) ringer från nu och får sina fulla 5 minuter. Larmnotisen
  (`timer_alarm`, larmljud med `USAGE_ALARM`, vibration, `FLAG_INSISTENT` så att ljudet upprepas)
  har "+1 min" och "Stopp", och fullskärm till `ring/TimerAlarmActivity` (`showWhenLocked`,
  `turnScreenOn`, knappar på 64 dp, vanliga vyer för snabb kallstart) när bygget får
  (`canUseFullScreenIntent`, bara sideload). Play får en heads-up-notis. Efter 5 min tystnar
  larmet av sig självt och lämnar en tyst notis "Ringde 18:45".
- **Ringtjänsten (`ring/TimerRingingService`)** körs **bara medan något ringer**, aldrig under
  nedräkningen: typ `systemExempted` när exakta larm är tillåtna (Android 14+, appar med exakta
  larm som fortsätter ett larm i bakgrunden), annars `shortService` (systemet stoppar den efter
  ca 3 min, `onTimeout`). Den håller ett partial wake lock, visar en egen tyst notis ("2 timers
  ringer", "Stoppa alla") och stoppar sig själv senast efter 5,5 min (då tystar den först det som
  ringt för länge via motorn). Ljudet kommer från larmnotisen; **när den inte kan låta**
  (`TimerSystem.alarmNotificationAudible`: ingen notisbehörighet, eller kanalen `timer_alarm`
  avstängd, sänkt under "standard" – skuggans "Tyst" – eller utan ljud) spelar tjänsten
  larmljudet och vibrationen själv, och `TimerCapabilities.alarmMayBeSilent` varnar i kokläget,
  inställningarna och Behörigheter. Går tjänsten inte att starta (play, inexakt larm från
  bakgrunden) ringer notisen ensam.
  - *Granskningsfixar 0.2.0 (fix-data):* tjänstens notis är **ingen gruppsammanfattning** (tar
    appen bort en sammanfattning tar systemet barnen med sig, alltså larmen och "Ringde 18:45").
    Den låg på `timer_alarm` men tyst; sedan enhetstestet 2026-11-14 (B9) ligger den på
    `timer_ongoing` (kanalerna själva är oförändrade, se "Enhetstestet 2026-11-14: larmen"). Tjänsten **stoppas aldrig utifrån** (`stopService` direkt efter
    `startForegroundService` kan krascha appen innan `startForeground`): `AndroidRinger.stop`
    skickar ett startkommando och tjänsten stoppar sig själv med sitt start-id när inget ringer.
    Android spelar **ett notisljud åt gången**: när ett av två ringande larm stoppas postas det
    nyaste som fortfarande ringer om (`realertAlarm`, avbryt + ny post), så att dess ljud börjar
    igen. Låsskärmslarmet uppdaterar raderna på plats (TalkBack-fokus stannar) och sätter
    fönstertiteln "Pasta: tiden är ute". En skrivning som misslyckas (full disk) görs om vid nästa
    ändring, en fil som inte går att läsa skrivs aldrig över och läses igen, och varje ringlarm
    bär sin timer (`EXTRA_TIMER_SNAPSHOT`), så att den ringer även i en ny process vars fil saknar
    den. *Borttaget förblir borttaget (komplettering 0.2.0):* ett larm som redan avfyrats kan vänta
    på motorns lås medan användaren avbryter timern, och dess ögonblicksbild får då inte väcka den
    igen. `DefaultTimerController.mayRestore` återställer därför bara en LÖPANDE timer som saknas,
    vars id inte tagits bort i processen (gravstenar i minnet för allt som `cancel`, `clearFinished`
    eller annat tagit bort) och som aldrig fanns i en fil processen läst eller skrivit (id ≥ filens
    `next_id`; varje skrivning innehåller hela listan, så en fil med högre `next_id` utan timern
    betyder att den togs bort, även i en tidigare process). En förlorad fil läses som tom med
    `next_id` 1, så dess timers ringer ändå. *Verifierat på en riktig telefon 2026-11-14*
    (Samsung, Android 16, enhetstestet): appen dödades i bakgrunden och timern ringde i tid i en
    ny process. Fungerar inte `systemExempted` någon gång byter vi till `mediaPlayback` och skriver
    varför här.
- **Nedräkningen (`notification/AndroidTimerNotifier`):** en pågående, tyst notis per löpande eller
  pausad timer (`timer_ongoing`): nedräknande kronometer till `endsAt`, "Klar 18:45", Pausa/+1 min
  (pausad: "Pausad · 07:00 kvar", Fortsätt/Avbryt). Den ber om att bli *promoted ongoing*
  (`setRequestPromotedOngoing`), vilket Android 16 visar som en Live Update med nedräkningen i
  statusraden; äldre versioner visar samma notis. Notiserna tas bort när timern inte längre
  löper. Kanalerna skapas precis innan något postas.
  - **Samsung (enhetstestet 2026-11-14, T2):** One UI visar en nedräknande notis `when` som
    klockslaget, inte som en kronometer, så `AndroidTimerNotifier.useCustomCountdown` ger Samsung
    (och Android före 16) en egen nedräkningsvy med en Chronometer i stället. En sådan notis kan
    inte bli en Live Update (den kräver standardstilen), så **på Samsung syns ingen Live Update**:
    statusraden har bara timerikonen, och nedräkningen står i notisen i skuggan och på
    låsskärmen. En Live Update med nedräkning i statusraden väntas bara på Android 16 från andra
    tillverkare (Pixel, emulatorn).
- **Omstart, uppdatering, klockbyte (`alarm/TimerSystemEventReceiver`):** `BOOT_COMPLETED`,
  `MY_PACKAGE_REPLACED`, `TIME_SET`, `TIMEZONE_CHANGED` och
  `SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` (alla skyddade broadcasts; allt annat ignoreras)
  lägger tillbaka alla larm och notiser. Varje ny process gör samma sak när motorn skapas. Vid en
  manuell klockändring behåller en löpande timer sin återstående tid, mätt med
  `SystemClock.elapsedRealtime` (ankare i minnet); efter en omstart gäller sparad `endsAt`.
  Larmen läggs tillbaka efter första upplåsningen (`BOOT_COMPLETED`, filen ligger i
  credential-skyddad lagring).
- **Notisknappar** går till `alarm/TimerAlarmReceiver` (inte exporterad, bara våra egna
  `PendingIntent`, unika per timer via `tandem-timer://timer/<id>`).
- **Öppna appen från en timer:** `TimerIntents.openTimer(context, timer)` startar appens
  startaktivitet med `ACTION_OPEN_TIMER` och `EXTRA_TIMER_ID`, `EXTRA_RECIPE_ID`,
  `EXTRA_STEP_INDEX` (`CLEAR_TOP | SINGLE_TOP`, alltså `onNewIntent` i en körande app).
  `MainActivity` läser det i `onCreate` (bara en ny aktivitet, inte en återskapad) och
  `onNewIntent`; `navigation/TimerLaunch` tolkar extras försiktigt (aktiviteten är exporterad:
  ogiltiga id:n släpps, trasiga extras ger bara "öppna appen"). `AppViewModel` håller begäran i
  `SavedStateHandle` tills skalet har öppnat den (och glömmer den vid utloggning), och
  `ShellNavigationState.openTimer` lägger `CookKey(recipeId, startStep = stepIndex)` på den
  aktuella fliken, eller `TimersKey` för en timer utan recept; ett redan öppet kokläge för samma
  recept lämnas orört (sidan och Klart!-utkastet ligger i dess post).
- **Klockappen:** `TimerMode.CLOCK_APP` skickar `AlarmClock.ACTION_SET_TIMER` med längd (1 s–24 h),
  etikett och `EXTRA_SKIP_UI`; Tandem följer inte timern. Ingen klockapp →
  `ClockAppUnavailable`. En timer över 24 h (`TimerSystem.MAX_CLOCK_APP_DURATION`, t.ex.
  "Marinera 48 timmar") körs i Tandem i stället, så att den inte ringer ett dygn för tidigt.
- **Behörighet i sammanhanget:** `onNotificationPermissionResult` sparar att frågan ställts
  (`AppSettings.notificationPermissionAsked`) och postar notiserna för timers som redan löper.
  `TimerCapabilities` läses vid körning (`platform/AndroidTimerSystem`): manifestet avgör vilka
  behörigheter bygget har, så `:core:timer` behöver aldrig känna till flavorn.
- **Manifest:** behörigheterna (båda exakta larmbehörigheterna, se tabellen ovan), mottagarna,
  tjänsten (`systemExempted|shortService`) och aktiviteten ligger i
  `core/timer/src/main/AndroidManifest.xml`; sideload tar bort `SCHEDULE_EXACT_ALARM` och lägger
  till `USE_FULL_SCREEN_INTENT`, play tar bort `USE_EXACT_ALARM`. R8: AAPT2 behåller manifestets komponenter;
  `core/timer/consumer-rules.pro` håller dessutom deras namn stabila, eftersom väntande larm och
  notisknappar pekar på dem efter en uppdatering.
- **Tester (Robolectric):** `DefaultTimerControllerTest` kör motorn med de riktiga Android-delarna
  (`ShadowAlarmManager`, `ShadowNotificationManager`), `TestClock` och en falsk monoton klocka:
  exakt larmklocka och nedräkningsnotis (kronometer, Live Update-begäran, knappar), kanalerna,
  inexakt larm i play, pausa/fortsätt-matematik, +1 min (löpande och ringande), larmnotisen
  (kanal, kategori, `FLAG_INSISTENT`, fullskärm bara när det är tillåtet, knappar), två timers som
  ringer samtidigt och stoppas en i taget, "Stoppa alla", automatisk tystnad, sent larm, avbryt,
  utan notisbehörighet, svaret på behörighetsfrågan, klockappen, en ny motor på samma
  DataStore-fil, en skadad fil, omstart (nytt larm, förfallen timer ringer, gammalt larm noteras
  bara), klockbyte och att en ny process lägger tillbaka larmen. `TimerPlatformTest`:
  `AndroidTimerSystem` (behörigheter, avstängd larmkanal, klockappens intent), systemhändelserna,
  tjänstetypen och manifestet. `TimerStoreTest`: filformatet. I `:app` kontrollerar
  `TimerPermissionsManifestTest` det sammanslagna manifestet per flavor (sideload: `USE_EXACT_ALARM`
  och `USE_FULL_SCREEN_INTENT`, inte `SCHEDULE_EXACT_ALARM`; play tvärtom). CI kör båda:
  `:app:ciTest` kör alla appens tester i sideload och dessutom `testPlayDebugUnitTest`, filtrerat
  till just det testet (Release-flödets torrkörning bygger play men granskar inte manifestet).
<!-- /Fas 1b timer -->

<!-- Fas 1b kokläge -->
## Kokläge (`:feature:cook`, Fas 1b)

Kokläget (plan 6.2 "Kokläge", 6.5, 8.1, funktion #6–#8). `CookRoute(key, onClose)` →
`CookViewModel` (assisted injection med `CookKey`) → den tillståndslösa
`CookScreen(state, onAction)`. Bara gränssnitt i `:core:data`: `RecipeRepository`,
`PreferencesRepository`, `SettingsRepository`, `TimerController`, `CookLogRepository`,
`SyncRepository` och `kotlin.time.Clock` (`ClockModule`).

- **Sidor:** en sida per steg (`HorizontalPager`), sist "Klart!". Ett recept utan steg får en
  sida med alla ingredienser. Sidan, portionerna, den öppna ingredienssektionen, avbockade rader,
  valda enheter, betyg, kommentar, loggade portioner och en timer som väntar på notisfrågan ligger
  i `SavedStateHandle` (Bundle-typer: timern som en sträng, `PendingTimer.encode`), så allt
  överlever rotation, storleksbyte och processdöd; timers lever i `TimerController`.
- **Mängder:** `RecipeDisplay.build` i de valda portionerna, samma regler som receptvyn och
  Tandoors webb (mallar i stegtexten skalas). Portionerna börjar som `CookKey.servings` (detaljens
  val, Idags planerade portioner) eller receptets sparade val; en ändring i kokläget sparas som
  receptets val, precis som i detaljen.
- **Timers:** `StepTimerSuggestions.suggest(instruction, Step.time, språk)` ger stegets knappar
  ("Starta 5 min", 64 dp). Tiderna i texten är understrukna och går att trycka på: stegets
  Markdown visas av `ui/StepInstruction` (`core:ui`s `Markdown`), som letar upp varje förslags
  text (`textRange` i källtexten) i den synliga texten (`timerSpans`, ren funktion). En träff som
  korsar en Markdown-markör blir inte tryckbar, knappen finns ändå. De tryckbara orden är ingen
  egen TalkBack-post (knapparna gör samma sak). Etiketten är "<stegets namn eller receptets> ·
  <förslaget>".
- **Timerkomponenter (`:core:ui` `timer/`):** `TimerStartButton`, `TimerBar` (ringande först,
  sedan äldst först, rullar inuti när de inte får plats), `TimerBarItem`, `TimerCard`
  (surfplatta, timerlistan), `KitchenIconButton` (64 dp), `TimerActions`, `formatRemaining`
  ("7:39", avrundat uppåt), `timerDurationText`, `timerDescription` (TalkBack) och
  `rememberTimerNow()`, som tickar en gång per sekund med `LocalTimerClock` (tester sätter en
  `TestClock` och `LocalTimerTicks = false`). Ringande timer: felbehållaren, larmikon, "Stoppa"
  och en `liveRegion`.
- **Notiser i sammanhanget (plan 8.7):** första timern med `capabilities.shouldAskForNotifications`
  (och timer i appen) visar först en förklaring ("Vill du höra timern när skärmen är låst?");
  "Fortsätt" startar systemdialogen (`RequestPermission` i routen), svaret går till
  `onNotificationPermissionResult` och timern startar oavsett svar. "Inte nu" startar timern och
  frågar inte igen under samma kokläge. Därefter: `alarmMayBeSilent` → kort med "Inställningar"
  (appens notisinställningar); `alarmMayBeLate` (play utan exakta larm) → "Timern kan larma lite
  för sent" med "Tillåt" (`ACTION_REQUEST_SCHEDULE_EXACT_ALARM`) och "Inte nu"
  (`exactAlarmPromptDismissed`, sedan bara en rad). Inga råa behörighetsnamn. Behörigheterna
  läses om vid varje `ON_RESUME`.
- **Layout (`CookLayout`, från fönstret, aldrig från enhetstypen):** under 600 dp `PHONE`
  (ingredienserna och portionerna i en utfällbar sektion på sidan, timerraden och
  Föregående/Nästa längst ned); från 600 dp `TWO_PANE` (surfplatta i båda orienteringarna,
  telefon liggande: portioner, stegets ingredienser och aktiva timers som kort till vänster, steget
  till höger; från 840 dp större stegtext); bordsläge (`currentWindowAdaptiveInfoV2()
  .windowPosture.isTabletop`) `TABLETOP`: steget i övre halvan, timers och knappar under vecket.
- **Övrigt:** skärmen hålls på (`View.keepScreenOn` medan kokläget visas), A−/A+ sparas med
  `setCookTextScale` och gäller stegtexten (`cookStep`, 28 sp, 34 sp brett), "Kokläge alltid
  mörkt" lägger ett mörkt `TandemTheme` (och ljusa systemikoner) runt bara kokläget. Tangentbord:
  pil höger/vänster, Page Down/Up och mellanslag (Skift+mellanslag bakåt), via en `focusTarget`
  utan semantik. Alla tryckytor i kokläget är minst 64 dp. Volymknapparna som bläddrare (plan 8.1
  "Handsfree") är inte med.
- **Rättelser från 0.2.0-granskningen (fix-ui):**
  - *Två paneler:* sidopanelen delas i en rullande övre del (portioner, ingredienser) och en fast
    nedre del med timers (ringande först, högst 60 % av panelen, rullar inuti) och varningar, så
    "Stopp" och "+1 min" alltid syns. Kortare paneler än 560 dp (telefon liggande) visar timerna
    som rader.
  - *Bordsläge:* det vågräta gångjärnet läses från `windowPosture.hingeList` (fönsterpixlar) och
    räknas om till kolumnens läge (`onGloballyPositioned`), så övre delen (rubrik och steg) slutar
    vid gångjärnets överkant och knapparna börjar under det (`tabletopSplit`). Utan gångjärn delas
    skärmen jämnt. `CookScreen(fold = …)` låter testerna ge ett eget gångjärn.
  - *Korta fönster (delad skärm):* varningar och timerraden delar ett område på högst 40 % (33 %
    under 480 dp) som rullar inuti, så steget behåller plats och Föregående/Nästa mäts alltid i
    full höjd; under 480 dp blir varningarna en rad. Vid teckenskala 1,5+ i en smal panel staplas
    Föregående/Nästa utan ikoner.
  - *Fönsterflaggor:* skärm-på och ljusa systemikoner räknas per fönster (`CookWindowState`), så
    när ett kokläge ersätter ett annat (Navigation 3 håller kvar det gamla under övergången)
    stänger det gamla inte av dem för det nya. "Kokläge alltid mörkt" har ett enda anrop av
    innehållet (`TandemDarkTheme`), så inställningen byter färger utan att kasta tillståndet.
  - *Varning efter orsak:* ringtjänsten spelar larmet själv när notisen inte kan låta (fix-data),
    så varningen säger vad som faktiskt saknas. Utan notiser ringer larmet men kan bara stoppas i
    Tandem → appens notisinställningar; tystad eller avstängd larmkanal → larmet visas inte över
    låsskärmen → kanalens egen sida (`ACTION_CHANNEL_NOTIFICATION_SETTINGS`, `timer_alarm`).
  - *TalkBack:* "Steg 3 av 6: <namn>" är en artig live-region, en startad timer läses upp
    (`CookEffect.Announce`), paus/fortsätt är samma knapp så fokus stannar.
  - *Tidsdetektering* läser den synliga texten (`stepPlainText`, utan Markdown-tecken, radbrytningar
    som mellanslag), så "Koka **10** minuter" hittas och etiketter aldrig får radbrytningar.
  - *"Klart!"* visar var posten tar vägen efter synkens paus (`CookLogSendState`: nu, offline,
    säkert läge, logga in igen, synken pausar) och felsidan skiljer offline, borttaget recept,
    nekad inloggning och övriga fel.
- **"Klart!" (Stitch kokl_ge_klart, utan snabbintryck och "Dela bild", som Tandoor saknar):**
  portioner (hela, `servingsOf`, ändringsbara), 1–5 stjärnor (radiogrupp, samma stjärna igen tar
  bort betyget), kommentar och "Spara i kokloggen" → `CookLogRepository.logCooked` med
  `cookedAt = clock.now()`, sedan `TimerController.clearFinished()`, en toast ("Sparat i
  kokloggen", "… skickas när du är online igen", "Sparat i demot") och tillbaka. Fel: snackbar och
  knappen går att trycka igen.
- **Timerlistan (`TimersKey`):** `TimersRoute` / `TimersScreen` med alla timers som kort, "Rensa
  klara", en timer med recept öppnar kokläget vid sitt steg.
- **Ingångar:** "Börja laga" i receptdetaljen (`RecipeDetailRoute(onStartCooking)`, visas när
  detaljen finns, med portionerna som visas) och "Laga" på Ikväll-kortet
  (`TodayRoute(onStartCooking)`, matsedelns portioner). Skalet: `feature:cook` som beroende,
  `ShellFeatures.Cook/Timers`, `entry<CookKey>` och `entry<TimersKey>` på den flik kokläget
  öppnades från (`CookKey` döljer navigeringen på alla bredder).
- **Från en timer:** notisen, larmet och timerraden i skalet öppnar kokläget vid timerns steg
  (se "Öppna appen från en timer" under Timers). Är kokläget för samma recept redan öppet
  (var som helst i den visade stacken) visas det i stället för ett nytt, och det bläddrar till
  timerns steg (`ShellNavigationState.openCook` + `CookPageRequest`); portioner och "Klart!"
  behålls. En timer från en annan källa (demoläget eller ett annat konto, `CookTimer.sourceKey`
  / `TimerSource`) öppnar timerlistan, aldrig samma recept-id i den aktiva källan.
- **Stegbilder** (fix-ui, 0.2.0): Tandoors `Step.file.preview` (bara satt för bilder;
  `file_download` är en inloggad nedladdning av vilken fil som helst och används inte) blir
  `Step.imageUrl` → kolumnen `step.image_url` (Room-schema 3, `MIGRATION_2_3`) → `StepDisplay` →
  `CookStep`, och ritas under stegtexten. Synken hämtar stegbilderna för samma recept som
  receptbilderna (fästa, planerade, senast visade; alla med "Ladda ner alla recept"). Detaljer
  som 0.1.0 sparade och vars server-JSON har en stegbild (`file.preview` ej tom) markerar
  `MIGRATION_2_3` för ny hämtning (`TandemMigrations.MARK_DETAILS_WITH_STEP_PHOTOS`:
  `fetched_at = NULL`, `raw_json` kvar så att receptet går att läsa offline); synken hämtar dem
  en gång (`RecipeDao.getIdsMarkedForRefetch`, inom taket per körning) och mappningen fyller
  `step.image_url`. URL:en kan inte fyllas i SQL: den går genom `MediaUrls.resolve` med kontots
  bas-URL. Fakta: FACTS 2.6.13 "Fas 1 m" (`fas1/recipe-step-file.json`).
- **"Inte nu"** på notisfrågan sparas i `SavedStateHandle` (frågan kommer inte igen i samma
  kokläge, även efter rotation) och visar varningen "Notiser är avstängda" medan en timer går.
- **Tester:** `CookViewModelTest` (sidor, portioner i ingredienser och mallar, sparat val, förslag,
  timers från knappar, två timers som ringer, notisfrågan, klockappen, varningar, textstorlek,
  Klart! online/offline/demo/fel, processdöd), `CookLogicTest` (`timerSpans`, layoutval),
  `CookScreenTest` (Compose: knappar, tangentbord, timerraden, ingredienssektionen, portioner,
  Klart!, surfplattans paneler), `CookScreenshotTest` (telefon, hög telefon, telefon liggande,
  surfplatta liggande och stående, bordsläge; ljust/mörkt, svenska, textstorlek 2; ringande,
  pausad, notisfrågan, varningar, Klart!, timerlistan; artefakten `screenshots`, `cook/`),
  `CookAccessibilityTest` (ATF för samma tillstånd) och i `core:ui` `TimerComponentsTest` och
  `TimerFormatTest`.
<!-- /Fas 1b kokläge -->

<!-- fix-bygg: tillgänglighetskontroller -->
### Tillgänglighetskontroller (ATF) i UI-testerna

Plan 5.6 och Fas 1:s "Klart när" kräver att tillgänglighetskontrollerna i UI-testerna är gröna.
`:core:testing` har `assertAccessible()` (`accessibility/AccessibilityChecks.kt`), som kör
Googles Accessibility Test Framework på varje fönster i kompositionen (även ett öppet bottenark
eller en dialog) med förvalet `LATEST`: tryckytor på minst 48 dp, etikett på allt som går att
trycka på, kontrast för text och ikoner mätt på en riktig skärmbild (Robolectrics NATIVE-grafik),
dubbla eller överlappande klickytor m.m. Testet fallerar på ATF:s fel **och** varningar.
Composes egen `enableAccessibilityChecks()` gör ingenting under Robolectric (b/332778271), därför
Roborazzis ATF-integration (`roborazzi-accessibility-check`).

Testerna som kör ATF: `CoreUiAccessibilityTest` (`core:ui`: receptkort och -rader, metaraden,
ingrediensrader, stegkort, statusbanners, säkert läge, tomt/fel/laddar, demo; ljust och mörkt),
`RecipeAccessibilityTest` (`feature:recipes`: rutnät, lista, textstorlek 2, offline, filter,
nyckelordsarket, receptvyn med omräkningar och bråk, ej nedladdat offline, surfplattans
list-detalj), `TodayAccessibilityTest` (`feature:home`: Idag med alla karuseller, inget planerat,
offline, demo, laddar, textstorlek 2, surfplatta) och `RecoveryAccessibilityTest` (`:app`).
`CoreUiAccessibilityTest.theChecksRunAndFail` kräver att en liten knapp utan etikett fallerar,
eftersom Roborazzi annars hoppar över kontrollen tyst (API under 34 eller äldre grafikläge).

Undantag beslutas på ett ställe, `TandemAccessibility`, smalt och med motivering: kontrast för
**inaktiverade** kontroller (WCAG 1.4.3 undantar dem; Material ritar dem med 38 % med flit) och
samma **kryssruta** två gånger (Tandoor visar ett stegs ingredienser igen under steget, båda
raderna delar samma bockade läge). Ett nytt fynd rättas i komponenten; undantag kräver en
kommentar som säger varför fyndet är avsiktligt.

Skärmbilderna (Roborazzi) spelas in och granskas för hand så länge
`tandem.screenshots.verify=false`; jämförelsen mot incheckade referensbilder och pseudospråken
beskrivs under "Fas 1b – CI" → "Skärmbilder".
<!-- /fix-bygg: tillgänglighetskontroller -->

## Navigering

Navigation 3, en back stack per flik (`ShellNavigationState` i `:feature:shell`), nycklar
`@Serializable` så att stackarna överlever processdöd (R8-reglerna i `app/proguard-rules.pro`
täcker alla `@Serializable`-klasser under `casa.moller.tandem`).

- **Mönstret:** en feature exponerar *routes*, composables med callbacks, t.ex.
  `RecipesRoute(onOpenRecipe)`, `RecipeDetailRoute(recipeId, onBack, onOpenRecipe, onOpenOnWeb)`
  och `TodayRoute(onOpenRecipe, onOpenRecipes, onOpenWeek)`. Featuren känner inte till andra
  features eller skalet. Destinationer inom en feature har egna nycklar i featuren
  (`RecipeDetailKey` i `:feature:recipes`, `CookKey` i `:feature:cook`).
- **Värden är `:feature:shell`** (undantaget från regeln feature → feature, kontrolleras av
  `checkModuleGraph`). Skalet visar routerna via `ShellFeatures` och gör callbacks till nycklar.
  Skalets tester använder platshållare i stället för routerna, så de behöver aldrig Hilt.
- **ViewModels:** varje post får en egen `ViewModelStore` (per flik), så `hiltViewModel()` i en
  route lever lika länge som posten ligger i sin fliks stack, även när fliken är dold.
- **Helskärm ovanför flikraden:** nycklar som implementerar `FullScreenDestination` (`:core:ui`)
  döljer bottenraden på kompakta fönster (telefon stående). På bredare fönster står railen kvar,
  om inte nyckeln sätter `hidesNavigationOnAllWidths` (kokläget).
- **Kort skena och etiketter (enhetstestet 2026-11-14, omgång 3, B21/B22):** ett fönster som får
  den hopfällda skenan men är under 480 dp högt (`shellUsesShortRail`, telefon i liggande läge)
  ritar skalets egen korta skena (`ShellNavigationSuite.kt`): Material 3:s `WideNavigationRailItem`
  i en centrerad kolumn i Materials `NavigationSuiteScaffoldLayout` (samma visa/dölj och insets),
  utan skenans 44 dp toppmarginal. Etiketter på alla flikar, annars bara på den valda, annars inga
  (ikonerna bär då namnet för TalkBack), det första som ryms i höjden; ryms inte ens ikonerna
  rullar kolumnen. Bottenraden visar bara ikoner när någon av de fem etiketterna inte ryms på en
  rad i sin femtedel av bredden. Materials adaptiva riktlinjer behåller en skena (inte en
  bottenrad) på ett kort brett fönster, så höjden går till innehållet. Innehållet ligger alltid på
  samma plats i kompositionen (Materials `NavigationSuiteScaffoldLayout` för alla tre), annars
  tappar en vridning mellan bottenrad och kort skena skärmarnas sparade tillstånd och ViewModels
  (röktestets vridning i kokläget hittade det; `ShellNavigationDeviceTest` prövar det med
  `StateRestorationTester`). Testtaggar `shell:tab:<flik>` och `shell:short-rail`.
- **List-detalj:** fliken Recept är list-panelen i en Navigation 3 list-detail-scen
  (`ListDetailSceneStrategy` ur `material3-adaptive-navigation3`). På medium/expanded visas ett
  recept som öppnas från listan i detaljpanelen bredvid listan; ett nytt val ersätter det
  öppna. Innan något valts visas `RecipeDetailPanePlaceholder`. Ett recept som öppnas från en
  annan flik (Idag) fyller innehållsytan bredvid railen. Tillbaka tar bort en post i taget.
- **Statuschip och demobanner:** skalet tillhandahåller `LocalAppChrome` (`:core:ui`); skärmarna
  visar `AppChromeStatusChip()` i toppfältet och `AppChromeDemoBanner()` överst.

<!-- Fas 1 recept-ui -->
## Recept (`:feature:recipes`)

Receptlistan och receptvyn (plan 6.2, funktion #3–#5). Skärmarna är tillståndslösa
(`RecipeListScreen(state, onAction)`, `RecipeDetailScreen(state, onAction)`); routerna i
`RecipesRoutes.kt` hämtar ViewModel med `hiltViewModel()` och visar engångshändelser som snackbar.

- **Lista** (`list/`): `RecipeListViewModel` söker lokalt direkt vid varje tangenttryck
  (`RecipeRepository.observeRecipes`) och, när enheten är online och frågan smalnar av listan,
  även på servern efter 400 ms paus (`searchServer`, aldrig i demoläget eller med "bara
  nedladdade"). Serverträffar som inte finns lokalt läggs efter de lokala, utan dubbletter.
  Frågan sparas i `SavedStateHandle`; rutnät/lista sparas per enhet i en egen liten
  Preferences-DataStore (`RecipeListPreferences`, filen `recipe_list_ui`) – ett UI-val, inte
  kontodata, därför inte i `core:datastore`. Dra-för-att-uppdatera begär en synk
  (`SyncReason.USER_REFRESH`) och visar indikatorn tills synken är klar (högst 2 s om den aldrig
  startar). Offline tonas recept utan sparad detalj ned med molnikon.
  Granskningen av 0.1.0 (fix-ui): listans indata har inga platshållarvärden (`onStart`), så när
  skärmen prenumererar igen efter 5 s står den visade listan, layouten och scrollpositionen kvar
  tills Room svarat. `RecipeListUiState.syncError` (synkens `lastError`, utom offline och
  "Logga in igen") visar `ErrorState` med "Försök igen" i stället för "Inga recept än", och en
  dra-för-att-uppdatera vars synk misslyckas ger snackbaren "Kunde inte synka: <fel>". Scaffolden
  räknar tangentbordet (`WindowInsets.ime`) till innehållets insets. På expanded-fönster (från
  840 dp) är nyckelords- och livsmedelsväljaren en sidopanel (`FilterPickerPanel`) bredvid
  recepten, eller i deras ställe i den smala listpanelen; annars bottenark (`FilterPickerSheet`).
  Komplettering 0.1.0: **livsmedelsfilter** (plan 6.2 "livsmedel"): `RecipeQuery.foodIds` kräver
  en ingrediens av varje valt livsmedel – lokalt en `EXISTS` per livsmedel på `ingredient.food_id`
  (bara recept med sparad detalj har ingredienser), på servern `foods_and` (kontraktstestet
  `foods.and*`). Väljaren listar `RecipeRepository.observeFoods()`: livsmedelslistan från synken
  plus livsmedel i sparade recept som listan saknar (`ReferenceDao.observeFilterFoods`; demoläget
  har ingen livsmedelslista). Valda alternativ står först när väljaren öppnas. Dra-för-att-uppdatera
  ersätter en pågående synk (`REPLACE`), som då slutar avbruten; indikatorn väntar därför på en
  körning som startat **efter** begäran (`SyncStatus.runsStarted`), och interna stoppmarkörer
  (`SyncStop`, `TandemError.isTransientSyncStop`: avbruten, kontot bytt) visas aldrig som "Kunde
  inte synka" eller felläge. Samma filter gäller receptdetaljen (`refreshRecipe` efter en
  utloggning ger varken meddelande eller felläge) och introts första synk (en avbruten körning
  ger inget "Försök igen" utan går vidare som "Fortsätt i bakgrunden").
- **Detalj** (`detail/`): `RecipeDetailViewModel` (assisted injection med recept-id) visar
  sparad kopia direkt, tyst uppdatering, "Visar sparad version" offline och felläge med
  "Försök igen" när inget finns sparat. Portioner sparas per recept i repositoryt;
  avbockade rader och vald enhet gäller bara sessionen (`SavedStateHandle`). Ingrediensrader och
  stegtexter byggs i ViewModel med `core:domain`s `RecipeDisplay.build(recipe, servings,
  preferences, style)` – samma regler som Tandoors webb (skalning, `use_fractions` /
  `ingredient_decimals`, plural utom för exakt 1, alltså även `1⁄2 lökar`, rubriker, `no_amount`,
  anteckningar, mallar), se "Receptvisning" nedan. `style` (decimalkomma, bråktecken) skickar
  skärmen från sin locale med `RecipeDetailAction.SetNumberStyle`, så texten följer ett byte av
  appspråk. Tryck på en mängd växlar mellan enheterna i serverns `conversions`
  (`IngredientRow.Item.unitAt`, dubbletten av den egna enheten tas bort).
  TalkBack: en ingrediensrad är en post "<mängd> <livsmedel>, <anteckning>" med kryssruta, och
  enhetsbytet finns bara som radens egen åtgärd "Visa i annan enhet" (pillret går att trycka på
  men är ingen egen post). Mängden läses via `core:domain`s `spokenNumbers` (`³⁄₁₆ tsk` →
  `3/16 tsk`); `MarkdownText(spokenText = …)` gör samma sak för stegtexter med sådana bråk.
  "Öppna på webben" öppnar `<server>/recipe/<id>/` i en Custom Tab (skalet, `androidx.browser`,
  vanlig webbläsare som reserv).
- **Steg och Markdown:** stegtexten är Markdown. Appen har en egen liten läsare i
  `core:ui` (`casa.moller.tandem.core.ui.markdown.Markdown`, ren Kotlin utan Android-typer, så
  den kan flyttas till en ren Kotlin-modul vid en iOS-port) och `MarkdownText` bredvid, i
  stället för ett bibliotek: stegtexterna använder bara fet,
  kursiv, listor, rubriker och länkar, och ett fullt CommonMark-bibliotek för Compose skulle
  följa egna Compose-/Material-versioner ovanpå vår pre-release av Material 3. Länkar blir bara
  klickbara för `http`, `https` och `mailto`.
- **Mallar** (`{{ scale(100) }}`, `{{ ingredients[0] }}`): renderas av `core:domain`s
  `TemplateRenderer` (via `RecipeDisplay.build`) för de valda portionerna. Kan Tandoor inte tolka
  mallen (`hasBrokenTemplate`) visas steget som det är skrivet med en rad om att mängderna inte
  skalas.
- **Webbparitet i vyn:** `RecipeDetailWebParityTest` kör den riktiga `RecipeDetailViewModel` med
  `core:testing`s fakes på fyra inspelade recept (`api-schema/fixtures/2.6.13/fas1/`, katalogen
  via systemegenskapen `tandem.fixturesDir` som i `core:domain`) vid halva och dubbla portioner,
  bråk av och på, och kräver exakt webbens rader och stegtexter ur `scaling-golden.json`.
- **Komponenter i `core:ui`** (`casa.moller.tandem.core.ui.recipe`): `RecipeCard`,
  `RecipeListItem`, `RecipeImage` (Coil 3 `AsyncImage` med appens gemensamma `ImageLoader`,
  övertoning och platshållare), `RatingStars`, `RecipeTimeLabel`, `OfflineBadge`,
  `NotDownloadedBadge`, `KeywordPill`, `ServingsStepper`, `IngredientRow`, `IngredientHeader`,
  `StepCard` och `MarkdownText`. Exempel för förhandsvisning ligger i `src/debug`; appens egna ord
  där kommer från `strings_samples.xml` (engelska och svenska), bara receptinnehållet är svenskt.
- **Ikoner:** receptskärmarnas ikoner är tillägg till `TandemIcons` i en egen fil
  (`icon/TandemIconsRecipes.kt`, `import casa.moller.tandem.core.designsystem.icon.Search`),
  så att parallella ändringar inte krockar i samma rader.
- **Surfplatta:** list-detalj enligt navigeringskontraktet; skalet skickar `selectedRecipeId`
  till `RecipesRoute`, så det öppna receptet markeras i listan. Detaljen visar två paneler som
  rullar var för sig när den är minst 720 dp bred: till vänster foto (högst 240 dp,
  `cappedAspectRatio` i `core:ui`), portioner och ingredienser, till höger titel, fakta,
  beskrivning och steg (plan 6.5: ingredienserna står kvar medan stegen rullar). Beskrivning och
  stegtext har läsbar radlängd (`maxReadingWidth`). `tablet_detail_steps_scrolled_light` visar
  stegpanelen rullad till slutet med ingredienserna kvar.
- **Skärmbilder:** `RecipesScreenshotTest` (telefon 412×915, hög telefon, medium 700×1000 stående,
  surfplatta 1280×800 liggande; ljust/mörkt, engelska/svenska, textstorlek 2,0) och
  `RecipeComponentsScreenshotTest` i `core:ui` sparas i artefakten `screenshots`
  (`build/outputs/roborazzi/recipes/` resp. `ui/`). `phone_tall_detail_templates_*` visar det
  inspelade receptet Krämig svamppasta med mallar, halverat med bråk och dubblerat på svenska.
<!-- /Fas 1 recept-ui -->

## Idag, första synken, serverstatus och återställning (Fas 1)

- **Idag (`:feature:home`):** `TodayRoute` → `HomeViewModel` (`HomeRepository` + `SyncRepository`)
  → den tillståndslösa `TodayScreen(state, onAction)`. "Ikväll" är dagens måltid vars måltidstyp
  börjar från 15:00 (annars dagens sista måltid utan tid); övriga måltider idag och imorgon visas
  som rader, sedan karusellerna som har recept. `HomeRepository.refresh()` körs en gång när fliken
  öppnas och sedan bara vid dra-för-att-uppdatera/"Synka nu" (som också ber synken om
  `USER_REFRESH`; synkens Idag-steg delar `homeMutex` och 2-minutersgolvet med `refreshHome`,
  så matsedeln och karusellerna hämtas en gång per drag). Når den inte servern (`TandemError.isConnectivityProblem` i `:core:model`)
  visas det som hämtats senast med en offlineruta. Från 840 dp bredd: två kolumner
  (idag_surfplatta_*), annars en kolumn.
- **Första synken (`:feature:onboarding`):** efter "Fortsätt" i ansluten-steget följer
  `OnboardingViewModel` `SyncRepository.firstSync()` (steg `FIRST_SYNC`). "Fortsätt i
  bakgrunden" avslutar bara bevakningen, inte synken. Vid fel: "Försök igen" eller "Fortsätt
  ändå"; nekar Tandoor inloggningen (`Unauthorized`) "Logga in igen" (tillbaka till
  inloggningssteget) i stället för "Försök igen", utan löfte om nya försök i bakgrunden. På Samsung (`OnboardingConfig.showBatteryTip`, sätts i appens `OnboardingConfigModule`)
  kommer ett tips om batterioptimering med en länk till appens systeminställningar (bara en
  Intent, ingen behörighet). Introt avslutas med händelsen `OnboardingEvent.Finished`.
- **Serverstatus (`:core:ui` `status/`, kopplat i skalet):** `LoginExpiredBanner` (Tandoor
  godtar inte längre enhetens token, `SyncStatus.pause == UNAUTHORIZED`: "Logga in igen" öppnar
  introt vid serversteget med kontots adress ifylld via `AppViewModel.logInAgain`; samma
  användare och space behåller recept och utkorg), `SafeModeBanner` (otestad version,
  blockerar inget), `SafeModeInfoScreen` (vad säkert läge innebär, länk till releaserna på
  GitHub), `ServerTooOldNotice` (för gammal Tandoor: ersätter innehållet i alla flikar utom Mer)
  och `OfflineNotice`. Kroken i skalet är `ServerStatusFrame` (`:feature:shell` `status/`), som
  lägger bannern ovanför flikinnehållet och förbrukar statusradens inset; statuschipet visar
  "Offline" när den senaste serverkontrollen inte nådde servern. Där ligger också
  `ServerUpdatedBanner` (versionsbyte utan notis, se "Versionsbyte" nedan).
- **Återställning (`:app`):** `RecoveryRoute` + `RecoveryViewModel`. "Exportera väntande
  ändringar" delar utkorgen som JSON-text via delningsarket genom gränssnittet
  `PendingChangesExporter` (`:core:data`). Det injiceras som `Optional` (`@BindsOptionalOf` i
  `app/.../di/PendingChangesModule.kt`); `:core:sync` binder `RoomPendingChangesExporter`, så
  exporten finns i appen.
- **Ikoner:** nya ikoner för de här skärmarna ligger i `TandemIconsStatus.kt` (samma källa och
  kontroll som övriga, se `assets/licenses/NOTICE.txt`).
- **Skärmdumpar:** `TodayScreenshotTest`, `OnboardingFirstSyncScreenshotTest`,
  `ServerStatusScreenshotTest` och `RecoveryScreenshotTest` (telefon 412×915 dp, medium stående
  800×1280 dp, surfplatta liggande 1280×800 dp; ljust/mörkt, engelska/svenska, textskala 2).

<!-- Fas 1b inställningar -->
## Väntande ändringar (efter 0.10.0; `:core:model`, `:core:data`, `:core:database`, `:core:sync`, `:feature:shell`)

**Vad användaren ser:** Mer → Väntande ändringar (raden finns när ett konto är anslutet, med antal
som bricka och "3 ändringar väntar, 1 behöver åtgärd"). Varje rad i utkorgen blir en rad på sidan:
typ (Diagnostikens `settings_diagnostics_kind_*`), vad som gjordes ("Bockade av Mjölk"; verbet
först så att svenskans genus aldrig behöver böjas, ett substantiv som "Avbockning" när namnet inte
finns på telefonen), när och läget: **Väntar** (med "Nästa försök hh:mm" för en rad som hålls undan
efter eget serverfel, "Skickas efter en annan ändring" för en rad med `depends_on`), **Skickas**
(IN_FLIGHT), **Behöver åtgärd** (FAILED, med orsaken från `OutboxHealth.problemOf`) och **Konflikt**
(FAILED med `RecipeEditPayloads.CONFLICT` eller `MealPlanPayloads.CONFLICT`). Stoppade rader står
överst. "Synka nu", "Försök alla igen", "Släng alla"; per rad "Försök igen" och "Släng"; en konflikt
får "Öppna receptet" eller "Öppna Veckan" i stället för "Försök igen", eftersom den löses där som
förut. Varje radknapp har en TalkBack-etikett med ändringens namn ("Släng: Inköpslistan: Bockade av
Mjölk"), annars blir de dubbletter för ATF. Bannern "2 ändringar har stoppats" (`StoppedChangesBanner`,
`SyncStatus.failedChanges`) visas i `ServerStatusFrame` med "Visa" (öppnar sidan på Mer-fliken) och
"Dölj" (tills fler stoppas; inte på sidan själv, inte bredvid "Logga in igen", aldrig i demoläget).

**Data (`DefaultPendingChangesRepository`):** `observeChanges` kombinerar `OutboxDao.observeAll`,
`OutboxBackoff.changes` och en tick var 30:e sekund; namnen läses ur nyttolasten och annars ur
telefonens kopia (`PendingChangeNames`), vad som följer med vid "Släng" räknas av `PendingChangeGraph`
(transitivt `depends_on`; en CREATE av ett objekt skapat på telefonen tar objektets övriga rader och
för ett recept dess `recipe`-rader; en receptkonflikt tar bildändringen som kom med den, som "Släng
ändringen" på receptet). En rad som skickas slängs aldrig.

- **Synka nu:** `OutboxBackoff.clear` släpper alla undanhållna rader och `SyncReason.USER_REFRESH`
  körs direkt (tömningen sist i `SyncEngine.run`).
- **Försök igen:** `OutboxDao.retryRefused` går upp till den översta FAILED-raden som raden väntar på
  och tar tillbaka hela kedjan, med `attempts = MIN(attempts, 1)`: felbudgeten för serverfel börjar om,
  men en rad som har skickats förut säger det fortfarande, så att en CREATE letar efter ett tappat svar
  innan den postar igen och senare ändringar inte slås ihop med den. Ett nekat "Klart!" blir PENDING
  och räknas igen (`CookLogDao.requeueRejected`). Konflikter försöks aldrig härifrån.
- **Släng:** i en transaktion; ett "Klart!" blir DROPPED med `CookLogProblems.DISCARDED`, raderna går
  med `deleteWithDependents` (lokala rader för objekt som aldrig skickades går med, som förut), och
  foto- och stegfilskopior som ingen kvarvarande rad nämner raderas. **Känd begränsning:** en slängd
  ändring av ett objekt som redan finns på servern ligger kvar i telefonens kopia tills nästa
  läsning av objektet (inköpslistan läses om helt vid appstart).

**Utloggning:** dialogen säger hur många ändringar som försvinner, med "Synka först", "Exportera
ändringar", "Visa ändringar" och **Logga ut ändå** (kontosidans "Ta bort ändå"). Byte av konto visar
ingen dialog: varje konto har sin egen utkorg (`account_id`) och ingenting försvinner.

**Prov i CI:** `OutboxDaoTest.retryRefusedRequeuesTheChainWithAttemptsAtMostOne`,
`OutboxBackoffTest.heldRowsTellWhenTheyGoAgainAndClearLetsThemAllGo`, `PendingChangesRepositoryTest`
(namn, status, kedjan vid nytt försök, kokloggen, beroenden, foton, nästa försök, räkningen i
`SyncStatus`), `PendingChangesViewModelTest`, `PendingChangesShellTest` (bannern, Mer-raden),
`PendingChangesAccessibilityTest` (ATF) och referensbilder `pending_*` (ljust, mörkt, svenska,
engelska, textstorlek 2, telefon och surfplatta). Room-schemat är oförändrat.

## Inställningar, diagnostik och skalet (Fas 1b)

Plan 6.2 "Inställningar" och 1a:s öppna punkter i skalet. Allt UI ligger i `:feature:shell`;
datadelen i `:core:datastore` och `:core:sync`.

- **Mer** (`more/MoreScreen`): kontot (namn, server, space, Tandoor-version, "Logga ut"), sedan
  raderna Synk och lagring, Utseende, Kokläge och timers, Behörigheter och Språk med en kort
  sammanfattning var (`ShellUiState.settings`, `SettingsSummary`: `ShellViewModel` läser
  `SettingsRepository` och `TimerController.capabilities`), och Diagnostik och Om Tandem. Temat
  ligger inte längre direkt under Mer utan under Utseende. Kontokortet visar också *Funktioner på
  servern* (`ShellUiState.serverFeatures` från `ServerStatus.capabilities`, med egna namn, aldrig
  API-namnen; fix-ui). Sedan Fas 2 också hushållets namn och rollen (gäst tydligt) och raden
  "Konton och servrar", se "Konton och servrar" nedan. **Logga ut** med ändringar i outboxen
  (`ShellUiState.pendingChanges` = `SyncStatus.pendingChanges`) säger "N ändringar har inte
  skickats" och att utloggningen raderar dem (plan 4.2 p4), med "Skicka först" (`retrySync`)
  när en synk kan skicka dem; utloggningen är fortfarande möjlig. Bara en vald rad har
  `selected` i semantiken (annars läser TalkBack "inte vald" på varje rad).
- **Undersidorna** (`settings/`): tillståndslösa `XScreen(state, onAction)` och en
  `SettingsViewModel` per navigeringspost (`hiltViewModel()`, varje sida samlar bara sitt eget
  `StateFlow`, `WhileSubscribed`). Varje ändring sparas direkt; ett misslyckat skrivande ger en
  snackbar (`SettingsEffect.Message`). Skalet visar dem via `SettingsPages` (som `ShellFeatures`,
  egen fil): produktionen `RouteSettingsPages`, testerna `FixedSettingsPages` med fasta
  tillstånd, så skalets tester aldrig behöver Hilt.
- **Surfplatta** (mer_inst_llningar_surfplatta): `MoreKey` är listpanel och alla Mer-sidor
  (`NavKey.isMorePage`: inställningarna, Språk, Om, Licenser, licenstext) detaljpaneler i samma
  `ListDetailSceneStrategy` som recepten. En rad i listan ersätter den öppna sidan (och det som
  öppnats från den) och markeras (`SettingsRow(selected)`); innan något valts visas
  `SettingsPanePlaceholder`. På telefon en sida i taget som förut.
- **Utseende:** tema system/ljust/mörkt (`AppearanceRepository`, appen sätter
  `UiModeManager.setApplicationNightMode`, gäller direkt i hela appen), "Dynamisk färg"
  (`AppViewModel` → `TandemTheme(dynamicColor)` i `MainActivity`; minSdk 34 har alltid
  Material You), kokläges textstorlek (`CookTextScale`, samma steg som A−/A+ i kokläget, med
  ett provexempel) och "Kokläget alltid mörkt". Kokläget läser de tre (även dynamisk färg) ur
  `SettingsRepository` och lägger själv sitt mörka tema (`CookTheme` i `:feature:cook`).
  `core:designsystem` har dessutom `TandemThemeChoice` (det närmaste temats val, så ett inre
  `TandemTheme` ärver dynamisk färg) och `TandemDarkTheme(enabled)` för samma sak i andra skärmar.
- **Kokläge och timers ("Beteende"):** timer i Tandem eller i klockappen
  (`SettingsRepository.setTimerMode`; klockappen går inte att välja utan klockapp). Varnar med
  länk till behörigheterna när `TimerCapabilities.alarmMayBeSilent`/`alarmMayBeLate`.
- **Synk och lagring:** senaste synk, paus, väntande ändringar och "Synka nu"; intervallet
  15 min/1 h/6 h/"bara när jag öppnar appen" (`SyncStarter` följer `SyncInterval` och kontot:
  `WorkManagerSyncScheduler.schedulePeriodic(interval)` med `UPDATE`, `MANUAL`, utloggning och
  demoläget avbryter den periodiska synken). "Ladda ner alla recept" (`downloadAllRecipes`): varje
  synk hämtar även detaljer och bilder för recept som saknar dem (och, sedan granskningen av
  0.2.0, detaljer som är äldre än receptets `updated_at` på servern, med 5 min marginal för
  klockskillnad; bilder som redan ligger i Coils diskcache hoppas över även i en ny process), högst
  `SyncSchedule.MAX_DOWNLOAD_ALL_PER_RUN` (400) per körning och fortfarande två åt gången; att slå
  på den startar en synk direkt. Förloppet och en uppskattning (genomsnittlig storlek per sparat
  recept med bild) kommer från `OfflineStorageRepository` (`DefaultOfflineStorageRepository`:
  antal, databasfilernas storlek, bildcachens storlek, mäts om medan sidan visas). "Rensa
  bildcache" tömmer Coils minnes- och diskcache; bilder till sparade recept hämtas igen vid nästa
  synk.
- **Behörigheter** (k_kets_beh_righeter_systemguide med korrigeringarna): en översikt, aldrig ett
  tvingat steg och aldrig råa behörighetsnamn. Rader för notiser, larmljudet (kanalen
  `timer_alarm`), larm i rätt tid (exakta larm; i sideload alltid tillåtet), larm på låsskärmen
  (bara sideload) och batterisparläge (bara på tillverkare som stoppar appar i bakgrunden,
  `BatteryAdvice`). Varje rad öppnar rätt systemskärm (`SystemSetting`: appens notiser, kanalen,
  `ACTION_REQUEST_SCHEDULE_EXACT_ALARM`, `ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT`, appens sida),
  med appens sida som reserv. Läses om när skärmen visas igen (`refreshCapabilities`).
- **Diagnostik:** versioner, uppmätt kallstart och senaste fulla synk mot målen i Fas 1 "Klart
  när" (under 1,5 s; ungefär 300 recept på under 60 s), och "Exportera logg" via delningsarket
  (`ACTION_SEND` text/plain, inget skickas av appen själv). `DefaultDiagnosticsRepository`
  (`:core:sync`, ersätter den tillfälliga bindningen; `TemporaryFas1bModule.kt` är borttagen)
  bygger loggen bara av värden appen själv valt: versioner, kapabiliteter, timerbehörigheter,
  inställningar, synkstatus, utkorgen som antal per typ/läge och rader med försök (inga
  kroppar), feltyper (`describe`, aldrig serverns fritext), mätningarna och den senaste
  kraschloggen (tvättad när den skrevs). Fritext som ändå kommer med går genom
  `CrashLogFormatter.redact`. Ingen serveradress, inget användar- eller space-namn, ingen token,
  ingen e-post (`SettingsAndDiagnosticsTest` kontrollerar det).
- **Mätningarna** sparas i en egen liten Preferences-fil (`DiagnosticsStore`,
  `diagnostics.preferences_pb`). Kallstart: från `Process.getStartRequestedUptimeMillis` till
  första skärmen med innehåll (Idag eller receptlistan anropar `reportFullyDrawn` via `core:ui`s
  `ReportContentReady`), bara när processen startades för att visa appen (`ColdStart` i `:app`)
  och högst 30 s. Full synk: en lyckad körning som läste alla översikter **för första gången**
  (inget tidigare synkdatum, alltså första synken eller ett nytt konto), från start till slutet av
  de vanliga detaljerna (index, översikter, fästa/planerade/visade detaljer), med antalet recept i
  indexet. "Ladda ner alla"-detaljer, bilder och utkorgen räknas inte, och en senare omläsning
  (ett recept blev synligt) skriver inte över värdet (granskningen av 0.2.0).
- **Banner för hållen synk** (`status/SyncHeldBackBanner`, 1a:s öppna punkt): `SyncPause.BLOCKED`
  ("Servern nekar Tandem just nu") och `CIRCUIT_BREAKER` ("Synken tar en kort paus") ovanför
  flikarna med "Försök igen" (en synk som användaren bad om; den går förbi kretsbrytaren, en
  blockering väntar på serverns tid). Aldrig i demoläget, aldrig tillsammans med "Logga in igen".
- **Timerraden på alla flikar** (`timer/ShellTimerHud`, plan 8.1 "Timer-HUD"): så länge en timer
  löper, är pausad eller ringer visar skalet en smal rad under flikinnehållet (ovanför
  bottenraden, eller ovanför systemets navigeringsfält när bottenraden är dold). Den visar den
  mest brådskande timern (en som ringer, annars den äldsta, `core:ui`s `sortedForDisplay`) med
  namn och nedräkning (`rememberTimerNow`, `formatRemaining`; namnet kortas, tiden aldrig, med
  tabellsiffror), "Alla (3)" för timerlistan (`TimersKey`, inte medan timern ringer, så inget
  liknar larmets "+1 min") och "Stopp" när den ringer (`ShellActions.stopTimer` →
  `TimerController.stopRinging`). Ett tryck öppnar kokläget vid timerns recept och steg
  (`ShellNavigationState.openTimerOf` → `openCook`: ett redan öppet kokläge för receptet återanvänds
  och bläddrar dit), en timer utan recept eller från en annan källa öppnar timerlistan. Raden visas inte i kokläget eller i
  timerlistan, som visar timers själva. Timers kommer från `ShellUiState.timers`
  (`TimerController.timers` via `ShellViewModel`). TalkBack läser timern som en knapp
  (`timerDescription`), inte nedräkningen varje sekund. Tester fryser klockan (`FrozenTimers`:
  `LocalTimerClock`, `LocalTimerTicks = false`).
- **Tester:** `SettingsViewModelTest`, `ShellViewModelTest` (sammanfattningar, hållen synk,
  timerraden), `ShellScaffoldTest` (varje rad öppnar sin sida, länkar mellan sidor, surfplattans
  list-detalj med vald rad, bannern, timerraden), `SettingsScreenshotTest` och
  `TimerHudScreenshotTest` (telefon, hög telefon, surfplatta;
  ljust, mörkt, svenska, textstorlek 2) och ATF i `SettingsAccessibilityTest` (alla sidor och
  lägen) och `ShellAccessibilityTest` (skalets Fas 0-skärmar: Mer, Språk, Om, Licenser,
  licenstext, utloggningsdialogen, säkert läge, alla banners och timerraden). I `:core:sync`
  `SettingsAndDiagnosticsTest` (ladda ner allt, full synk, intervallet, lagring, loggens innehåll).
<!-- /Fas 1b inställningar -->

<!-- Fas 1 domain -->
<!-- Fas 2 inköp-ui -->
## Handla (`:feature:shopping`, Fas 2)

Fliken Handla (plan 6.2 "Handla", #10, #11, #13, #14, gästläget #42; Stitch `ink_pslista_*`,
`butiksl_ge`, `ink_pslista_handla_surfplatta`). Bygger bara på gränssnitten i `:core:data`
(`ShoppingRepository`, `SupermarketRepository`, `IngredientParser`, `SpacePermissionsRepository`,
`ForegroundSync`, `SyncRepository`, `PreferencesRepository`); implementationerna kommer från
inköpets databana.

| Route (nyckel) | ViewModel | Skärm |
|---|---|---|
| `ShoppingRoute` (`ShoppingKey`, `ShoppingListKey`) | `ShoppingViewModel` (assisted, `ShoppingListKey`) | `ShoppingScreen` |
| `StoreModeRoute` (`StoreModeKey`) | `StoreModeViewModel` (assisted) | `StoreModeScreen` |
| `ShoppingListChoiceRoute` (`ShoppingListChoiceKey`) | `StoreChoiceViewModel` | `StoreChoiceScreen` |
| `ShoppingHistoryRoute` (`ShoppingHistoryKey`) | `ShoppingHistoryViewModel` | `ShoppingHistoryScreen` |

- **Data:** `ShoppingSource` slår ihop listan, butikerna, kategorierna, behörigheten, inställningarna
  och synkläget. Att samla den startar `ForegroundSync.keepFresh(ShoppingList)`, så listan pollas
  bara medan listan eller butiksläget syns (`WhileSubscribed` + `collectAsStateWithLifecycle`).
  En "köp senare"-rad flyttar tillbaka till sin gång när tiden har gått, utan databasändring.
- **Ordning (`ShoppingGrouping`, ren):** ej avbockade rader per kategori i den valda butikens
  gångordning, sedan kategorier som butiken saknar (efter namn) och sist "Övrigt" (ingen eller okänd
  kategori). Utan butik: efter kategorinamn. Inom en gång efter livsmedlets namn. Fördröjda rader
  hamnar i "Köp senare" (först förfallna först), avbockade i "Avbockat" (senast först, hopfällt).
- **Butik:** nyckelns `supermarketId` gäller tills användaren väljer butik; valet sparas per enhet
  (`SupermarketRepository.selectSupermarket`, också för gäster). `ShoppingListChoiceKey` visar bara
  butiksvalet och anropar `onChosen(null, null)` när valet är sparat; de namngivna listorna är chips
  på själva listan (valet ligger i `SavedStateHandle`, nya rader hamnar på den valda listan).
- **Rader:** minst 64 dp höga (plan 6.6, `kitchenTouchTarget`), en rad är **en** nod för TalkBack
  ("2 dl grädde, Mejeri, avbockad"); tryck eller svep
  åt slutet bockar av, svep åt början = "köp senare"/"köp nu", lång tryckning = ändra. "Köp senare"
  och "Ändra" finns också som TalkBack-åtgärder. Ändringar visar en snackbar med "Ångra" (bocka av,
  bocka av alla i en gång, köp senare, lägg till, ta bort; ta bort lägger tillbaka varan som en ny
  rad utan receptetikett).
- **Lägg till (#11):** fältet tolkas lokalt (`IngredientParser.parseLocally`) medan man skriver och
  förhandsvisas; Tandoors parser (som skapar livsmedel) anropas först vid "Lägg till", och misslyckas
  den används den lokala tolkningen. Flera varor per rad, komma eller semikolon (decimalkomma
  stannar). Förslag (`observeSuggestions`) för varan som skrivs och "Köpt nyligen" ur historiken.
  Bottenark på telefon, fast sidopanel på bredare fönster.
- **Ändra:** livsmedel, mängd och enhet (`ShoppingRepository.update`) och livsmedlets gång
  (`SupermarketRepository.setFoodCategory`, gäller hela spacet; inte för ett livsmedel som skapats
  offline). Gränssnittet har ingen anteckning per rad, så den går inte att ändra.
- **Köp senare (#14):** nu + Tandoors `default_delay` timmar; "köp nu" ångrar med `null`.
- **Butiksläge (#13):** bara det som är kvar att köpa, rader på minst 64 dp med stor text, gångarnas
  rubriker står kvar överst (`stickyHeader`) och skärmen hålls tänd medan det visas.
- **Dela som text:** byggs i appen ur samma gruppering som skärmen (rubrik, gångar, "- 2 dl grädde",
  vanliga bråk), inte med `ShoppingRepository.shareText`, och öppnar Androids delningsark.
- **Lägen:** tomt (med "Köpt nyligen"), offline/pausad/inloggning/säkert läge med antal väntande
  ändringar, gäst (inga redigeringskontroller alls, skrivningar ignoreras i ViewModel också), demo
  (skalets banner; demodatan kommer från repositoryt).
- **Surfplatta (plan 6.5):** från 640 dp listbredd står avdelningarna i två kolumner (staggered
  grid; "Övrigt" sist över båda kolumnerna, TalkBack läser i butikens ordning), alltså på
  surfplatta i båda orienteringarna och på telefon i liggande läge. Den fasta sidopanelen (lägg
  till, listor, butiker, butiksläge, historik) kommer först från 980 dp fönsterbredd (340 dp panel +
  två kolumner, surfplatta liggande); smalare fönster har fältet "Lägg till vara…" och chipsen
  ovanför listan som på telefon.
- **Tester:** `ShoppingGroupingTest` (ordning, delning av fritext, format, delningstext),
  `ShoppingViewModelTest` och `StoreModeViewModelTest` (fakes ur `:core:testing`),
  `ShoppingScreenTest` (semantik, åtgärder, gäst, surfplatta, routen med ångra),
  `ShoppingAccessibilityTest` (ATF) och `ShoppingScreenshotTest`/`ShoppingPseudoLocaleScreenshotTest`
  (`feature/shopping/src/test/screenshots/shopping/`). Skärmarna och lägena står i `ShoppingShot`.
<!-- /Fas 2 inköp-ui -->

<!-- Fas 2 fix-ui -->
## Granskningen av Fas 2: skärmarna (fix-ui)

Rättelser efter granskningen av 0.3.0 i `feature/**`, `core:ui` och några små block i
`:core:sync`/`:core:data` (nämnda nedan):

- **Två kolumner och veckorutnätet i båda orienteringarna** (plan §10 "Klart när"): se Handla
  "Surfplatta" och Veckan "Layout" ovan.
- **Handla:** rader på 64 dp; flytt mellan Tandoors namngivna listor i ändringsarket (chipsen
  "Listor", sparas med "Spara" som `ShoppingRepository.setLists`); framstegsraden räknar bara det
  som bockats av idag (`ShoppingUiState.progressSince`) och butiksläget bara det som bockats sedan
  det öppnades (tiden i `SavedStateHandle`); "Ta bort <recept> från listan" och arkets "Ta bort från
  listan" har "Ångra" (`RemovedRecipeRows`: raderna som var kvar att köpa läggs tillbaka per
  listrecept med samma ingredienser, portioner, listor och måltid) och meddelandet räknar alla
  rader som togs bort; synkrutan har en egen text för kretsbrytaren (`ShoppingSyncNotice.BREAKER`)
  och visas inte för gäster.
- **Andras ändringar** (`ShoppingViewModel.otherChanges`/`StoreModeViewModel.otherChanges`): samlas
  bara medan skärmen är STARTED (`repeatOnLifecycle`), ändringarna från en läsning blir ett
  meddelande ("3 ändringar från andra i hushållet", `inBursts`) och `ShoppingSnackbars` låter dem
  aldrig ersätta eller köa före en egen snackbar med "Ångra".
- **Listans rader** har nycklar (`key(entry.id)`), så en svepning går aldrig vidare till raden som
  flyttar in på samma plats.
- **Skärmen tänd:** `core:ui` `KeepScreenOn()` räknar hållare per fönster och delas av kokläget och
  butiksläget (tidigare sparade butiksläget flaggan själv och kunde släcka kokläget).
- **Receptet:** "Planera" bredvid Favorit/Vill laga/Lägg i bok (`RecipeDetailRoute(onPlanMeal)`,
  skalet öppnar `PlanMealKey(idag, recipeId)`, inte för gäster). Lägg på inköpslistan läser receptet
  med `RecipeRepository.observeStoredRecipe` (ingen egen hämtning bredvid detaljvyn, ny
  standardmetod i `:core:data`, implementerad i `:core:sync`).
- **Böcker:** att ta bort ett recept ur en bok, Favoriter eller Vill laga har "Ångra" och säger
  varifrån det togs bort.
- **Konton:** det aktiva kontots kort har "Exportera ändringar" när ändringar väntar (dit
  Diagnostik hänvisar).
- **`:core:sync` (små block):** `OfflineFirstMealPlanRepository.delete` tar bort måltidens
  listrecept och rader lokalt och släpper deras osända rader (inget köas för dem, servern tar bort
  dem med måltiden); `OfflineFirstShoppingRepository` sparar en avbockad rad i `shopping_history`
  när den tas bort (Rensa, Ta bort, receptet från listan), så "Köpt nyligen" fylls även hos den som
  rensar; `DefaultForegroundSync` läser matsedeln högst var 60:e sekund räknat från förra läsningen
  av samma fönster (eller vecka), avbryter aldrig en påbörjad läsning, och en vecka utanför fönstret
  läses för sig (`MealPlanRepository.refreshWeek`, `MealPlanWindowReader.read(range)`).
- **Språk:** svenska snackbars med verbformer ("Smör togs bort", inte "borttagen"), konfliktdialogen
  "Din ändring"/"Behåll min ändring", "avdelning" genomgående, gästarket "Ändra böcker, favoriter
  och ”Vill laga”".
- **Tester:** `KeepScreenOnTest` (`:core:ui`), `ShoppingSnackbarsTest`, nya fall i
  `ShoppingViewModelTest`, `StoreModeViewModelTest`, `RecipeShoppingViewModelTest`,
  `ShoppingScreenTest` (två kolumner stående, TalkBack-ordning), `WeekViewModelTest`,
  `PlanMealViewModelTest`, `WeekScreenTest` (rutnät stående, måltidens beskrivning, lång tryckning,
  gästrutan), `BooksViewModelsTest`, `RecipePlanButtonTest`, `RecipeRepositoryTest` (en hämtning för
  två läsare), `ShoppingSyncTest` (historik efter Rensa, matsedelns polling) och
  `WeekShoppingSyncTest` (en borttagen måltids rader försvinner direkt utan "togs bort").
<!-- /Fas 2 fix-ui -->

<!-- Fas 2 böcker -->
## Böcker, favoriter och Vill laga (`:feature:recipes`, `:core:sync`, Fas 2)

Funktion #17 (plan 3.7, 6.2 "Böcker/Favoriter", B17) och gästläget #42 (plan 8.6). Stitch
`receptbok_master_detail_surfplatta`, `recept_s_k_filter_samlingar`, `tandem_g_stl_ge_skrivskyddat`.

**Data (`core/sync/.../book/`, bundet i `di/BookModule.kt`, som ersätter appens
`TemporaryFas2BookModule` och tar `SpacePermissionsRepository` ur `TemporaryFas2AccountModule`):**

| Gränssnitt | Implementation |
|---|---|
| `RecipeBookRepository` | `OfflineFirstRecipeBookRepository` (+ `observeFavoriteIds()`: egna favoriter, hjärtan) |
| `SpacePermissionsRepository` | `DefaultSpacePermissionsRepository` (`server_account.group_level`) |

- **Vilken bok är vad** (`core:domain` `RecipeBookRules`, rent): favoriter = en bok utan filter som
  heter "Favoriter"/"Favorites"/"Favourites", ev. med ägaren i parentes, eller har Kitshns
  `#KTSHNFAV` i beskrivningen; "Vill laga" = en smart bok vars filter bara söker nyckelordet
  `vill-laga` (eller heter "Vill laga"/"Want to cook"); annan bok med filter = smart; resten vanlig.
  `SmartFilter` utvärderar ett filter med bara `keywords_or`/`keywords_and` på enheten.
- **Bara egna böcker ändras** (plan 3.7): en skrivning till någon annans bok eller en smart bok ger
  `DataProblem.NOT_OWNER` innan något sparas (servern skulle svara 403; FACTS: en delad medlem kan
  *lägga till* men inte ta bort, appen skriver ändå aldrig). Gäst: `READ_ONLY`.
- **Favoriter per person:** "Favorit" lägger receptet i användarens egen favoritbok; finns ingen
  skapas "Favoriter (<namn>)" (namnet ur `core:sync` `strings_books.xml`) offline med tillfälligt id,
  och posten `depends_on` bokens CREATE med `book` i `refs`. Bokens CREATE bär appens nyckel
  `tandem_share_with_space`: avsändaren läser `GET /api/user/` och skickar `shared` = spacets andra
  användare (nyckeln skickas aldrig). Vyn Favoriter slår ihop allas favoritböcker.
- **Vill laga:** `RECIPE_KEYWORDS` på receptet (`{"keywords":{"vill-laga":true}}`, `base_snapshot`
  med motsatsen, så att av och på igen tar ut varandra). Avsändaren läser receptet färskt, skickar
  **hela** nyckelordslistan med eller utan `{name: "vill-laga"}` (servern återanvänder nyckelordet
  på namn) och sparar svaret som receptets detalj. Första gången skapas också filtret
  (`POST /api/custom-filter/` med nyckelordets **id**) och den smarta boken "Vill laga" (filtret som
  servern svarade), delade med spacet, om ingen syns än. Listan i appen = recept med nyckelordet,
  med köade ändringar ovanpå.
- **Läsning** (`BookSync`, med de små tabellerna i `SyncEngine` efter inköpslistan, via
  `BookSyncStep`): rollen (`SpaceRoleSync`: `user-space/all_personal`, spacets post, `group_level`
  admin/user/guest), sedan alla synliga böcker och poster; serverraderna ersätts, lokalt skapade
  rader står kvar och köade DELETE läggs på igen. Smarta böcker som inte går att utvärdera lokalt
  läses med `GET /api/recipe/?filter=<id>` (högst 5 × 100) och hålls i minnet (`SmartBookResults`).
- **Avsändare** (`BookOutboxHandlers.kt`): `recipe_book` (CREATE/DELETE; en CREATE som försökts förut
  letar först efter en egen bok med samma namn), `recipe_book_entry` (CREATE; 400 "unique set" eller
  ett förlorat svar blir den befintliga posten via `?recipe=`; 400 på `book`/`recipe` = borta,
  posten släpps; DELETE 404 = redan borta) och `recipe` (`RECIPE_KEYWORDS`).
- **Gästläget (#42):** rollen läses vid första synken efter inloggning och sedan med de små
  tabellerna, **före** listan och outboxen, och i varje körning så länge den är okänd (fix-data).
  En gäst köar ingenting: alla Fas 2-repositorier ger `READ_ONLY`, `logCooked` också,
  och `markViewed` sparar bara lokalt (ingen `VIEW_LOG`). Rader som köades innan rollen var känd
  skickas aldrig för en gäst (`OutboxSender`: FAILED `tandem.sync.read-only`), och en JSON-403 på
  en skrivning med en fungerande token blir en nekad rad, inte "logga in igen" (se
  "Granskningsrättelser"). Demoläget är aldrig skrivskyddat.
- **Demo:** `DemoBooks` (efter `DemoShopping`) gör demoinnehållets "Favoriter" till demoanvändarens
  favoritbok, "Vill laga" till den smarta boken på nyckelordet (recepten får nyckelordet) och lägger
  till Alex favoritbok, delad och skrivskyddad. Seedas en gång per version och språk.

**Gemensamma gästdelar (`core:ui` `readonly/ReadOnly.kt`) – för alla banor:** `ReadOnlyBanner()`
(en gång överst på en skärm med redigering; `compact = true` för listor), `ReadOnlySheet` /
`ReadOnlySheetContent` ("Det här kan en gäst göra", öppnas från bannern) och `ReadOnlyNote(text)`
(en rad med lås i stället för en kontroll). Skärmarna **döljer** skrivkontrollerna när
`SpacePermissions.readOnly`; ViewModels ignorerar skrivningar också. Används på Idag, i böckerna,
i receptets knappar och på Klart!-sidan (`CookUiState.readOnly`: varken betyg, kommentar eller
koklogg). Handla har sin egen gästruta sedan inköpsbanan.

**Skärmar (`feature/recipes/.../books/`):**

| Route (nyckel) | ViewModel | Skärm |
|---|---|---|
| `BooksRoute` (`BooksKey`) | `BooksViewModel` | `BooksScreen`: Favoriter och Vill laga, Mina böcker, Delade med mig (lås, "Från Alex · bara läsning"), "Ny bok" |
| `BookDetailRoute` (`BookDetailKey`), `FavoritesRoute`, `WantToCookRoute` | `BookRecipesViewModel` (assisted, `BookSource`) | `BookRecipesScreen`: förklaring (delad bok: varför den är skrivskyddad), rader med ta bort och i Vill laga "Planera" |
| `RecipeBookButtonsRoute` (i `RecipeDetailRoute`, slot `bookActions`) | `RecipeBookButtonsViewModel` (assisted, recept-id) | `RecipeBookButtons`: Favorit, Vill laga, Lägg i bok (ark med egna böcker och ny bok), "Favorit hos Alex" |
| i `RecipesRoute` | `RecipeCollectionsViewModel` | `RecipeCollectionsRow` ovanför filtren och hjärtat på korten (`core:ui` `RecipeFavorite`) |

Idag: `TodayBooksViewModel` (`:feature:home`) ger raden "Vill laga" (före karusellerna, "Visa alla"
→ `WantToCookKey`) och gästbannern. Mer: raden Receptböcker → `BooksKey`.

**Navigering och surfplatta:** `BooksKey` är listpanel och `BookDetailKey`/`FavoritesKey`/
`WantToCookKey` detaljpanel i skalets `ListDetailSceneStrategy` (`isBookPage`; en ny bok ersätter den
öppna). Öppnas en samling från receptlistans chips står den bredvid receptlistan. `ShellFeatures`
fick `onOpenWantToCook` (Today), `onOpenCollection` (Recipes) och `selectedBookId` (Books).

**Tester:** `RecipeBookRepositoryTest` (Robolectric, `FakeBookTandoor` i de inspelade formerna för
**2.6.13 och 2.7.1**: delad bok aldrig skriven, favoritbok offline med id-omskrivning och delning,
"unique set", köade ändringar efter omläsning, Vill laga med hela listan och den smarta boken, gäst,
demo), `RecipeBookRulesTest`, `BookServicesTest`, `DtoFixturesTest` (custom-filter, all_personal),
`BooksViewModelsTest`, `BooksScreenshotTest`/`BooksAccessibilityTest` (`BookShot`, referensbilder i
`feature/recipes/src/test/screenshots/books/`), Idag, Klart! och `core:ui` (hjärtan, gästdelar).
**Kontrakt:** `BookWritesContractTest` (eget steg i `contract.yml`) prövar som vanlig medlem mot
2.6.13 och 2.7.1: `GET /api/user/` är en lista, en egen favoritbok delad med spacet syns för
ägaren, poster (`?recipe=`, "unique set", 204/404), nyckelordslistan och den smarta boken med
filtret som servern svarade, och rollerna i `all_personal`.
<!-- /Fas 2 böcker -->

<!-- Fas 2 konto -->
## Konton och servrar (`:feature:shell`, `:core:sync`, `:core:data`, Fas 2)

Beslut B14 (ett aktivt konto per enhet, byte i appen), plan 6.2 "Konto/server", 8.6 "Hushåll";
Stitch `konto_servrar` (utan "Kopiera backup-sträng" och "Rensa alla sparade konton", med serverns
riktiga namn och version).

**Data:**

| Gränssnitt | Implementation | Innehåll |
|---|---|---|
| `account.AccountDirectory` (`:core:data`) | `DefaultAccountDirectory` (`:core:sync`, `di/AccountModule.kt`, ersätter appens `TemporaryFas2AccountModule`, den sista; filen `TemporaryFas2Module.kt` är därmed borttagen) | `observeAccounts` (sparade konton med hushåll, roll, osända ändringar, kompatibilitet; demoläget är aldrig ett konto), `switchTo`, `observeHousehold`/`refreshHousehold`, `remove(id, revokeToken, discardPendingChanges)`, `exportPendingChanges(id)` |
| `account.AccountSessions` (`:core:data`, ny) | `DefaultAccountRepository` (samma objekt och skrivlås som inloggningen) | `activate(id)` (lämnar demoläget), `remove(id, revokeToken)`; `logout` använder samma väg |

- **Byte:** bara det aktiva kontot ändras (`AppSettings.activeAccountId`); allt annat följer
  sessionen. `ActiveSourceProvider` ger repositorierna det nya kontots rader och server,
  `SyncStarter` ber om `ACCOUNT_CHANGED`, som nu **ersätter** en väntande eller pågående
  engångssynk (`WorkManagerSyncScheduler.policyFor`), en pågående `OutboxSender.drain` för det
  gamla kontot slutar vid nästa rad (`RemoteCaller.isCurrent`), `SyncEngine` och läsarna avbryter
  som förut vid byte av källa, och pollingen läser den nya källan. Varje konto behåller sina rader
  och sin outbox (alla tabeller har `account_id`), så ett byte tillbaka fortsätter där det var.
  Från demoläget ber bytet självt om kontots synk (startaren gör det bara mellan två konton).
- **Timers och kokläget** bär källan (`TimerSource`: kontots id eller demo) sedan 0.2.0; efter ett
  byte är skalets `timerSource` och `AppSettings.activeAccountId` det nya kontot, så en timer från
  det gamla kontot öppnar timerlistan, aldrig fel recept.
- **Borttagning:** `remove` vägrar så länge kontot har rader i outboxen och
  `discardPendingChanges` är falskt (`AccountRemoval.PendingChanges(antal)`); en oläsbar outbox
  tar inte bort något. Sedan tas konto och token bort (`AccountSessions.remove`, token återkallas
  bara om Tandem skapade den), och `AccountMirror.removeForgotten` tar bort kontots rader i alla
  tabeller och bildcachen direkt (en borttagning av ett annat konto ändrar inte sessionen).
  Exporten är samma JSON som återställningsskärmens (`RoomPendingChangesExporter.exportAccount`):
  bara de köade operationerna, ingen token, ingen serveradress.
- **Ny inloggning till samma konto** (samma server och användare, t.ex. "Logga in igen" eller
  "Lägg till konto") behåller kontots lokala id, så outboxen och raderna står kvar
  (`MirrorDecision`: samma användare, space och server rensar inget).
- **Hushåll och roll:** `SpaceRoleSync` (böckernas bana) sparar nu också hushållet ur
  `/api/user-space/all_personal/` (`household {id, name}` eller null) i samma skrivning som rollen
  (`AccountDao.setMembership`), med de små tabellerna och vid `refreshHousehold`; `AccountMirror`
  behåller `household_name`. Ingen ny tabell eller kolumn (schema 4).

**UI (`feature/shell/.../accounts/`):**

| Route (nyckel) | ViewModel | Skärm |
|---|---|---|
| `RouteAccountsPage.Accounts` (`AccountsKey`, en Mer-sida: detaljpanel bredvid Mer på breda fönster) | `AccountsViewModel` | `AccountsScreen`: aktivt konto (server, space, hushåll, roll, version, inloggning, osända ändringar, "Synka nu"), andra konton ("Byt till …", "Ta bort …"), "Lägg till konto", "Logga ut från …", dialogen "Ta bort kontot?"/"Logga ut?" |

- Varje kontos uppgifter är **en** nod för TalkBack, knapparna följer efter. En gäst visas med
  ett chip "Gäst – bara läsning" och en förklaring.
- **Ta bort / logga ut med osända ändringar:** dialogen visar antalet, "Exportera ändringar"
  (delningsarket, `sharePendingChanges`) och för det aktiva kontot "Skicka först"; borttagningen
  kastar bara det antal som dialogen visade (`RemovalPrompt.warnedPending`), annars visas det nya
  antalet först. Mer:s egen utloggningsdialog fick också "Exportera ändringar"
  (`ShellActions.exportPendingChanges` → `ShellViewModel.pendingExports`).
- **Byte och utloggning** körs i applikationens scope och meddelas via `ShellMessageQueue`
  (`SWITCHED_ACCOUNT`, `ACCOUNT_REMOVED*`, för det aktiva kontot utloggningens meddelanden).
  Appen nycklar skalet per konto (`AppDestination.Shell(source)`), så ett byte startar ett nytt
  skal (nya bakåtstackar och ViewModels, som efter en utloggning).
- **Lägg till konto:** `AppViewModel.addAccount` öppnar introts serversteg med tomt fält och
  "Avbryt" tillbaka till kontot (samma flaggor som "Logga in igen"); introt loggar in med token
  (2.6) eller allauth (2.7) och gör det nya kontot aktivt. I demoläget leder knappen till "Anslut
  din Tandoor".
- **Mer:** kontokortet visar hushållet (`AccountDirectory.observeHousehold`) och rollen
  (`SpacePermissionsRepository`), och raden "Konton och servrar" med antalet sparade konton.

**Tester:** `AccountDirectoryTest` (`:core:sync`: listan med hushåll/roll/ändringar, demoläget är
inget konto, bytet håller raderna isär och stoppar det gamla kontots drain, byte från demoläget
ber om synk, borttagning varnar, exporterar bara kontots ändringar och tar sedan bort dess rader,
ny inloggning behåller ändringarna, hushållet ur `all_personal`), `DefaultAccountRepositoryTest`
(`activate`, `remove`), `SyncScheduleTest`, `AccountsViewModelTest`, `AccountsScreenTest`,
`AccountsKeyTest`, `ShellViewModelTest` (hushåll, roll, timerkälla efter byte, export),
`AppViewModelTest` (nytt skal per konto, "Lägg till konto"), `AccountsScreenshotTest`
(telefon stående/liggande, surfplatta i båda orienteringar, mörkt, textstorlek 2, svenska) och
`AccountsAccessibilityTest` (ATF).
<!-- /Fas 2 konto -->

## Receptvisning (`:core:domain`, Fas 1)

Ren Kotlin (JVM, JUnit 5) utan Android-typer. Allt som receptvyn och senare kokläget visar och
som beror på portionerna räknas här, likadant som Tandoors webb (plan §10 Fas 1, FACTS.md
"Fas 1 d" och "Fas 1 l"):

- **Ett anrop för UI:t:** `RecipeDisplay.build(recipe, servings, preferences, style)` ger
  `RecipeDisplayModel` med faktorn, alla ingrediensrader (`ingredients`, rubriker inräknade;
  `ingredientGroups` grupperade under rubrikerna) och stegen (`StepDisplay`: nummer, namn,
  instruktionen som Markdown med mallarna renderade, `hasBrokenTemplate`, stegets rader, tid,
  `show_as_header`, `show_ingredients_table`, delrecept). `style` kommer från UI:ts locale:
  `Locale.toNumberStyle()` (decimalkomma på svenska, typografiska bråk `1 ½`, `³⁄₁₁`).
- **Skalning och format** (`scaling/`): `ServingsScaling.factor` = valda portioner /
  max(`servings`, 1); `servings_text` är bara en etikett (`ServingsText.label`).
  `WebAmountFormat` avrundar som JavaScripts `toFixed` (det exakta binära värdet, `1.005` → `1`)
  eller ger bråk med nämnare ≤ 16 (Stern–Brocot som webbens `frac`); `PluralRule` väljer singular
  när |mängd − 1| < 0,0001, vid `no_amount` eller utan pluralnamn. Det äldre `FormatAmount` (egen
  avrundning, inte webbens) är borttaget; all mängdformatering går genom `WebAmountFormat`.
- **Ingrediensrader** (`IngredientDisplay`): rubrik = `note`; mängd och enhet bara när
  `!no_amount && amount != 0`; enhetsbyte i serverns `conversions`-ordning utan dubbletter
  (`Item.unitAt(index)` går runt i båda riktningarna).
- **Mallar** (`TemplateRenderer`): `{{ scale(N) }}`, `{{ ingredients[i] }}` och `.amount`,
  `.unit`, `.food`, `.note`. Enhetstexten skrivs för receptets egen mängd (som servern), livsmedlet
  för den skalade. JSON:en avrundar mängder till 4 decimaler; mallarna tar det exakta värdet ur
  radens första `conversions`-post (annars blir t.ex. 13/12 portioner av ⅔ `8⁄11` i stället för
  webbens `5⁄7`). Okända mallar står kvar som de skrevs; trasig syntax ger `hasBrokenTemplate`
  och instruktionen oförändrad. Insatt text Markdown-escapas.
- **Metadata** (`RecipeMeta.kt`): `DurationText.format(75)` = "1 h 15 min" (hårt mellanslag mellan
  tal och enhet), `RatingDisplay.of(rating, style)` (halva stjärnor, text med en decimal),
  `ServingsText`.
- **Webbparitet:** `RecipeDisplayGoldenTest` läser `api-schema/fixtures/2.6.13/fas1/` (sökvägen
  skickas som systemegenskapen `tandem.fixturesDir` från `core/domain/build.gradle.kts`) och
  kräver att varje ingrediensrad, varje mallvärde och varje stegtext är identisk med
  `scaling-golden.json` för alla 11 recept, portioner och bråk av/på (stegtexterna jämförs som
  synlig text: webbens HTML mot appens Markdown). Saknas filen hoppas testet över med ett
  tydligt meddelande.
- **KMP (B2):** de publika signaturerna är ren Kotlin; enda JVM-beroendena är
  `Locale.toNumberStyle()` och `java.math` internt i `WebAmountFormat.toFixed`.
<!-- /Fas 1 domain -->

## CI

`.github/workflows/pr.yml` körs vid varje push och pull request (inte när bara `docs/**` eller
`*.md` ändras). Jobbet:

1. validerar Gradle-wrappern,
2. sätter upp Temurin 21 och Gradle och hämtar Gradle-cachen med `actions/cache/restore`
   (nyckel efter katalog, wrapper och byggskript, med prefix-fallback). Bara körningen på `main`
   sparar cachen, så alla grenar kan läsa den; `contract.yml` och `release.yml` läser bara,
3. visar och kontrollerar Kotlin-/KSP-/AGP-versionerna på byggets classpath,
4. kör `./gradlew --continue ciLint ciTest :app:assembleSideloadDebug :build-logic:convention:test`
   (`ciLint` = ktlint, detekt, `checkModuleGraph` och Android Lint; `ciTest` = enhetstester och
   skärmbilder, inspelade eller jämförda, se "Fas 1b – CI"),
5. kontrollerar att Room-schemat i `core/database/schemas/` är incheckat (se Room),
6. laddar upp rapporter vid fel och debug-APK:n som artefakt (3 dagar på grenar, 7 på `main`).
   Debug-APK:n signeras med den publika debug-nyckeln `app/debug.p12`, så en nyare installeras
   ovanpå en äldre (se `docs/RELEASE.md`).

Taggar startar inte `pr.yml` eller `contract.yml` (de kör bara på grenar). `release.yml`
torrkör på lane-grenar när byggkonfigurationen ändras, inte på `main`.

`.github/workflows/smoke.yml` kör release-röktestet (nästa avsnitt) på en emulator: vid varje
push till `main`, vid varje push till en lane-gren **utom** när alla ändrade filer ligger på en
kort lista som varken når den minifierade appen eller testet (`docs/`, `*.md`, `LICENSE`,
`*/src/test/`, `contract-tests/`, de andra arbetsflödena utom `smoke.yml`/`release.yml`,
OpenAPI-schemat, `api-schema/used-endpoints.txt`, skripten som bara körs för hand, detekts
konfiguration och baslinjer, `renovate.json` och `:benchmark`), manuellt, och för varje
`v*`-tagg via `release.yml`, som inte publicerar om det fallerar. Listan är en undantagslista och
inte en lista över vad som triggar: Fas 1 visade att R8-känslig kod (Retrofit-tjänster,
`@Serializable`-DTO:er och navigeringsnycklar, Room-entiteter, `@HiltWorker`-arbetare,
modulberoenden), fixturerna som den falska servern serverar och texterna som testet letar efter
ligger överallt i `core/` och `feature/`. Jobbet *Decide whether to run* skriver ut de ändrade
filerna och `run=true/false`.

Kontraktstesterna i `:contract-tests` hoppas över om miljövariabeln `TANDOOR_URL` saknas.
Ett eget arbetsflöde (`contract.yml`) startar en tillfällig Tandoor i Actions och sätter den.
Peka aldrig `TANDOOR_URL` mot en produktionsserver.

<!-- Fas 1 kontrakt -->
Fas 1 (`Phase1ContractTest`) seedar samma tillfälliga server via API:t och spelar in
`api-schema/fixtures/2.6.13/fas1/` (artefakten `contract-recordings-<tagg>`); fakta står i
`api-schema/fixtures/2.6.13/FACTS.md` under "Fas 1". Skalningstabellen
`fas1/scaling-golden.json` tas fram i `contract.yml` genom att köra Tandoors egen webbkod
(utcheckad vid samma tagg, aldrig incheckad) med `contract-tests/web-scaling/golden.mjs`, som
jämför med den incheckade filen. `ScalingGoldenTest` (körs i `ciTest`, utan server) räknar om
tabellen med en oberoende Kotlin-implementation. Förnya fixturerna genom att ladda ned
artefakten från en grön `contract.yml`-körning och ersätta mappen i samma ändring som testet.
<!-- /Fas 1 kontrakt -->

<!-- Fas 1b ci -->
## Fas 1b – CI (detekt, skärmbilder, Tandoor-bevakning, Renovate, prestanda)

Plan §10 "I slutet" av Fas 1. Översikt över arbetsflödena:

| Arbetsflöde | När | Gör |
|---|---|---|
| `pr.yml` | varje push | ktlint, **detekt**, modulgrafen, Android Lint, enhetstester, skärmbilder, build-logic-tester, debug-APK |
| `smoke.yml` | push (utom undantagslistan), `main`, taggar | release-röktestet på emulator |
| `contract.yml` | push av kontraktstester; anropas av `tandoor-watch.yml` | kontraktssviten mot en tillfällig Tandoor |
| `tandoor-watch.yml` | varje natt 02:23 UTC, manuellt | nya Tandoor-versioner, kontraktssviten, ett ärende vid behov |
| `benchmark.yml` | måndagar 03:17 UTC, manuellt | Macrobenchmark och baslinjeprofilen på emulator |
| `screenshots.yml` | manuellt | spelar in referensbilderna och kontrollerar dem |

Emulatorn körs bara i `smoke.yml` och `benchmark.yml`. Alla läser Gradle-cachen som `main`:s
`pr.yml` skriver; ingen annan skriver den.

### detekt

`tandem.detekt` (alla moduler) kör detekt **2.0.0-alpha.6** (den enda linjen byggd på Kotlin 2.4,
se katalogen) i *light mode*, utan typupplösning och utan kompilering, över hela `src/` (main,
test, varianter), med Compose-reglerna `io.nlopez.compose.rules:detekt`. Bara den vanliga
uppgiften `detekt` används (`detekt.android.disabled=true`). `ciLint` beror på den; rapporter
(HTML, SARIF, checkstyle) hamnar i `build/reports/detekt/` och i artefakten `reports` vid fel.

- **Regler:** detekts standard plus `config/detekt/detekt.yml`. Formatering är ktlints jobb;
  regler som bara stör i Compose (långa parameterlistor, `@Composable` med stor bokstav, magiska
  tal i `@Preview`, ...) är avstängda eller undantar `@Composable`/`@Preview`, och ett antal
  Compose-korrekthetsregler (`RememberMissing`, `ModifierReused`, `MutableParams`, ...) är på.
  Varje avvikelse i filen har en motivering.
- **Baslinje:** `<modul>/detekt-baseline.xml` innehåller det som fanns när detekt infördes
  (inklusive de parallella Fas 1b-banornas kod, mest `TooGenericExceptionCaught` i `:core:sync`:s
  husstil "fånga allt utom `CancellationException` och gör det till ett `Outcome`"). **Ny kod ska
  vara ren.** Lägg aldrig till ny kod i en baslinje.
- **Undertrycka ett fynd:** bara där det sitter och med motivering, t.ex.

  ```kotlin
  // Kraschloggen ska fånga allt, även fel från tredjepartskod.
  @Suppress("TooGenericExceptionCaught")
  ```

  Gäller samma sak i hela kodbasen ändras regeln i `detekt.yml` (med motivering) i stället.
- **Ny baslinje** (bara när en regel slås på): `./gradlew detektBaseline` i CI (aldrig på
  servern), ladda ned filerna och checka in dem.

### Skärmbilder (Roborazzi: inspelning, jämförelse och pseudospråk)

En enda Gradle-egenskap i `gradle.properties` styr: **`tandem.screenshots.verify`**.

- `false`: `ciTest` **spelar in** varje skärmbild (`recordRoborazzi<Variant>`) och `pr.yml`
  laddar upp dem som artefakten `screenshots`.
- `true` (**på sedan 0.2.0**): `ciTest` **jämför** (`verifyRoborazzi<Variant>`) med referensbilderna i
  `<modul>/src/test/screenshots/` (kopieras först till `build/outputs/roborazzi/`). En ändrad
  eller **saknad** referensbild fäller testet och lämnar `<namn>_actual.png` och
  `<namn>_compare.png` i artefakten `screenshots`.

Referensbilder spelas bara in i CI (typsnitt och rendering skiljer mellan maskiner):
**Actions → Screenshots → Run workflow** kör `updateRoborazziGoldens` i alla moduler, laddar upp
`screenshot-goldens.tar` (artefakten `screenshot-goldens`, med sökvägar från roten) och kör sedan
samma tester igen med `-Ptandem.screenshots.verify=true` mot de nya bilderna, så att körningen
också visar att inspelning och jämförelse är överens på löparen.

**Jämförelsen är på** (0.2.0): 368 referensbilder (ca 34 MB) i åtta moduler, inspelade av
*Screenshots* på integrationsgrenen, granskade i urval och incheckade tillsammans med
`tandem.screenshots.verify=true`. Roborazzis tröskel är standard (0): en enda ändrad pixel fäller
`pr.yml`, vilket prövades med en avsiktligt ändrad pixel i en referensbild på en kastgren. Men en
pixel räknas som **lika** när färgen skiljer lite (Roborazzis standardjämförelse har en liten
färgtolerans): en referensbild som skiljer med enstaka färgsteg klarar jämförelsen fast en ny
inspelning skriver om den. Så låg nio bilder kvar från oktober tills komplettering-enhet checkade in
dem (se "Komplettering efter enhetstestet"); *Screenshots* listar nu varje fil som inspelningen
ändrar i sin sammanfattning, och den listan ska vara tom eller bara innehålla det man ändrat.

**Den som ändrar en skärm** (eller ett typsnitt, en färg, ett bibliotek som ritar):

1. Kör *Screenshots* på sin gren (Actions → Screenshots → Run workflow) och vänta på grönt.
2. Ladda ned artefakten `screenshot-goldens`, granska de ändrade bilderna och packa upp i roten:
   `tar -xf screenshot-goldens.tar` (ersätter alla referensbilder; `git status` visar vilka som
   ändrats).
3. Checka in bilderna i **samma** ändring som skärmen. En röd jämförelse lämnar
   `<namn>_actual.png` och `<namn>_compare.png` i artefakten `screenshots`.

**Pseudospråk** (plan 5.6/6.7): bibliotekens debug-bygge har `isPseudoLocalesEnabled`, så tester
kan använda `@Config(qualifiers = "en-rXA-...")` (lång, accentuerad text) och
`"ar-rXB-ldrtl-..."` (höger-till-vänster). `TodayPseudoLocaleScreenshotTest` (`:feature:home`),
`RecipesPseudoLocaleScreenshotTest` (`:feature:recipes`) och `CookPseudoLocaleScreenshotTest`
(`:feature:cook`) tar bilder av Idag, receptlistan/-vyn och kokläget (`*_en_xa.png`,
`*_ar_xb.png`); varje test kontrollerar också att pseudospråket verkligen genererades. Appens
`localeFilters` håller dem utanför alla APK:er.

### Tandoor-bevakning (`tandoor-watch.yml`)

Varje natt (och manuellt, med valfria extra taggar):

1. `contract-tests/watch/discover.py` läser de publika taggarna för `vabene1111/recipes` på Docker
   Hub (utan inloggning) och `TandoorVersionTable.TESTED` (`:core:network`). Matrisen blir 2.6.13
   (referensen, de incheckade fixturerna), 2.6.15, den nyaste releasen av varje linje från 2.6
   (t.ex. 2.7.x) och `latest`.
2. `contract.yml` körs som återanvändbart arbetsflöde (`workflow_call` med `tags`) med hela
   sviten: alla faser (Fas 0–3, Fas S och Fas 4:s klasser) och webbens skalningstabell.
3. `contract-tests/watch/report.py` jämför varje taggs observerade fakta (varje
   `observed-facts.json` i `PHASES`: `fas0`, `fas1`, `fas2`, `fasS`, `fas3`, `fas4.autoplan`,
   `fas4.fas3Rest`, `fas4.nutrition`, `fas4.editor`, `fas4.share`) med 2.6.13 i samma körning (UUID:er, sekunder, versionen och
   det testet självt skickade räknas bort, nyckelordens ordning spelar ingen roll) och skriver
   tabellen och diffen i jobbsammanfattningen. **En ny kontraktsklass som spelar in fakta ska in i
   `PHASES`,** annars jämförs de aldrig.
4. Bara på `main` och bara det jobbet har `issues: write` (`GITHUB_TOKEN`): en röd svit, en
   release som är nyare än `TESTED` eller ett ändrat faktum öppnar eller uppdaterar **ett**
   ärende, "Tandoor watch: upstream needs attention" (en kommentar bara när något nytt hänt, via
   ett fingeravtryck); en helt grön natt stänger det. Ärendet hittas på exakt titel **och**
   författaren `app/github-actions` (det äldsta vinner): repot är publikt, så vem som helst kan
   öppna ett ärende med samma titel, och det får aldrig ta över rapporten.

<!-- Fas 1b komplettering-1 -->
**Granskade skillnader per linje** (`contract-tests/watch/reviewed-changes.json`, `report.py
--reviewed`): när en ny linje (t.ex. 2.7) läggs i `TESTED` skrivs varje faktum som skiljer sig
från 2.6.13 in där, granskat mot appen: nyckel → förväntat nytt värde (normaliserad JSON-text
som i diffen), `null` för ett faktum som försvunnit, `"*"` för ett värde som ändras med varje
bygge (webbappens HTML med hashade filnamn). Rapporten visar dem i en hopfälld lista och de
kräver ingen åtgärd; ett faktum som inte står där, eller får ett annat värde, gör det. Filen
skrivs ur en körnings `contract-recordings-*`-artefakter (diffen mellan 2.6.13 och den nya
taggen), aldrig för hand utan granskning. Fas 3:s och Fas 4:s fakta jämfördes inte förrän
granskningen av Fas 4: skillnaderna (valideringsfel i nästlade listor kommer från 2.6.15 som ett
objekt med index som nycklar) står därför också på en egen rad "2.6", tagna ur körning 42195359951.
Redigerarens fakta jämfördes inte förrän komplettering 3 (körning 42309088559): inga skillnader.

**Tandoor 2.7 (komplettering 2026-10-25):** 2.7.0 tog bort `api-token-auth` (302 till
`/account/login/`). Appen loggar in via allauth headless (`TandoorAuthenticator`, se "Nätverk"),
och sviten har en 2.7-gren i `Phase0ContractTest` (inloggning, enhetstoken med `X-Session-Token`,
utloggning, konto utan space, spärren 3 per minut, från 2.7.7 5 per minut). Fixturerna och skillnaderna står i
`api-schema/fixtures/2.7.1/` (`FACTS.md`); `DtoFixturesTest` avkodar dem också. 2.7.1 och 2.7.2
står i `TESTED` (2.7.2 sedan 2026-10-29: bevakningen grön utan andra skillnader än de granskade;
2.7.3 sedan 2026-11-16, se "Tandoor 2.7.3 (komplettering-09)"),
och skillnaderna i `reviewed-changes.json` ("2.7"). **2.7.0 är inte testad med
flit**: den nekar varje skrivning med token ("CSRF Failed", `SessionAuthentication` före
OAuth2), så appen kör den i säkert läge; bevakningen testar bara den nyaste i varje linje, och
en körning med `extra-tags=2.7.0` är röd av just det skälet.

`contract.yml` körs också vid push som ändrar `core/network/**` eller `core/model/**` (det
appen läser från Tandoor), inte bara `contract-tests/**` och `api-schema/**`. Sviten
kompilerar inte mot `:core:network` (den är fristående med rå OkHttp), men en ändring i DTO:er
eller modeller ska prövas mot en riktig server samtidigt som mot de incheckade fixturerna.
<!-- /Fas 1b komplettering-1 -->

Ny Tandoor-version som är grön utan ändrade fakta: lägg till den i `TandoorVersionTable.TESTED` i
nästa appversion. Push till grenar som ändrar bevakningen kör allt men rör inga ärenden.

### Renovate (`renovate.json`)

Renovates GitHub-app är installerad för repot (av ägaren); konfigurationen ligger i
`renovate.json`. En gång i veckan (måndag före 07, svensk tid), bara versioner som är minst 14
dagar gamla, grupperat: AndroidX, Compose (BOM, Material 3, adaptive), byggverktygen (AGP,
Kotlin, KSP, Hilt – måste följas åt), testbibliotek, statisk analys, GitHub Actions och
Gradle-wrappern. GitHub Actions pinnas med digest och versionen som kommentar. **Automerge** bara
för patch-/digestuppdateringar av testbibliotek och Actions, och bara när CI är grönt
(Renovate slår ihop själv med rebase, så `main` förblir linjär). `rebaseWhen` är `auto`: en
automerge-gren som ligger efter `main` rebasas först och slås ihop först när CI är grönt mot det
**aktuella** `main` (med `conflicted` slogs den ihop på en bas den aldrig testats mot). Grenar
utan automerge rebasas bara vid konflikt, så att de inte kör om röktestet varje gång `main` rör
sig. Allt annat granskas för hand. `kotlinx-datetime` får aldrig en `-0.6.x-compat`-version (den
behåller det gamla `Instant`-API:t för bibliotek byggda mot 0.6 och är ingen uppgradering av 0.8.0;
Renovate föreslog den som PR #10 2026-11-16, stängd).
Dependency Dashboard-ärendet visar vad som väntar. Fixturer och skript undantas.
Go har bara en version att uppdatera: `golang:…-alpine` i `push-service/Dockerfile`.
`push-service.yml` läser den ur `FROM`-raden, så samma PR flyttar tester och image.

### Prestanda (`:benchmark`, `benchmark.yml`)

`:benchmark` är som `:smoke` en självinstrumenterande test-APK mot `:app`:s minifierade
sideload-bygge (paketet `casa.moller.tandem.minified`, som bara i den byggtypen är
`profileable`, `app/src/minified/AndroidManifest.xml`). Allt i demoläget, utan nät:

- `StartupBenchmark`: kallstart till Idag, `StartupMode.COLD`, 10 iterationer, med
  baslinjeprofilen (`CompilationMode.Partial(BaselineProfileMode.Require)`) och utan kompilering (`CompilationMode.None`).
- `RecipeListScrollBenchmark`: svep i receptlistan, bildtider (`FrameTimingMetric`).
- `BaselineProfileGenerator`: kallstart, receptlistan och ett recept som baslinjeprofil.

`benchmark.yml` (veckovis och manuellt, plus push som ändrar `benchmark/`) kör två jobb på var sin
emulator (API 36): mätningarna, med median/min/max och P50–P99 i jobbsammanfattningen
(`scripts/ci/benchmark-summary.py`), och generatorn mot ett minifierat bygge **utan** R8
(`-Ptandem.baselineProfile.generate=true`, så profilen har riktiga klassnamn som AGP sedan mappar
om i varje R8-bygge). Profilen laddas upp som artefakten `baseline-profile`; checka in den som
`app/src/main/baselineProfiles/baseline-prof.txt` (`androidx.profileinstaller` installerar den
även vid sidladdning). Den incheckade profilen (39 774 regler, 9 479 för Tandems egna klasser)
genererades i Fas S-kompletteringen på `main` 8600439, efter lat ML Kit och IO-rättelserna
(körning 41073481790; integrationens hade 39 740 / 9 258, 0.3.0:s 38 082 / 7 701, 0.2.0:s
35 473 / 5 713); förnya den när startvägen, listan eller receptvyn ändrats mycket
(Actions → Benchmark → Run workflow, ladda ned, ersätt filen). Mätjobbet kontrollerar att
profilen når AGP:s sammanslagna ART-profil (antalet regler för `casa/moller/tandem` står i
sammanfattningen) och att den R8-omskrivna binära profilen verkligen ligger i APK:n som mäts:
`assets/dexopt/baseline.prof` och `baseline.profm` måste finnas och `baseline.prof` vara minst
1 KB (storlekarna står i sammanfattningen), annars blir jobbet rött. På enheten kör
`StartupBenchmark` och `RecipeListScrollBenchmark` med `BaselineProfileMode.Require`, så en
APK utan installerbar profil fäller mätningen i stället för att tyst mäta utan profil.

**Fas S-kompletteringen (2026-10-30, emulator API 36, medianer och min–max):**

| Mätning | `main` 8600439, integrationens profil (41073481790) | grenen med den nya profilen (41083537033) |
|---|---|---|
| Kallstart med profil, första bildrutan | 2 007 ms (1 511–3 420) | 2 159 ms (1 537–2 965) |
| Kallstart med profil, Idag färdig | 4 728 ms (3 582–5 058) | 4 485 ms (3 593–5 272) |
| Kallstart utan kompilering, första bildrutan | 1 524 ms (1 444–2 149) | 1 567 ms (1 354–2 724) |
| Kallstart utan kompilering, Idag färdig | 3 664 ms (3 532–4 184) | 3 511 ms (3 307–4 134) |
| Svep i receptlistan, `frameDurationCpuMs` P50/P90/P99 | 96 / 155 / 339 ms | 99 / 158 / 383 ms |

Siffrorna ligger inom spridningen från integrationen nedan (första bildrutan 1 791, Idag färdig
4 105 ms med profil): lat start av ML Kit och IO-rättelserna syns inte som en förbättring på
emulatorn, och mätningen med profil är här långsammare än utan, vilket bara spridningen mellan
iterationer och löpare förklarar (min-värdena är lika). Kravet mäts på telefonen (se nedan).

**Mätningen vid 0.4.0-integrationen (2026-10-30, körning 41000587527 på
integrationsgrenen, emulator API 36, med 0.3.0:s profil; jämfört med 0.3.0-integrationen, körning
40306538195):**

| Mätning | 0.4.0 median (min–max) | 0.3.0 median |
|---|---|---|
| Kallstart med baslinjeprofil, första bildrutan (`timeToInitialDisplayMs`) | 1 791 ms (1 536–3 407) | 1 808 ms |
| Kallstart med baslinjeprofil, Idag färdig (`timeToFullDisplayMs`) | 4 105 ms (3 572–4 999) | 3 884 ms |
| Kallstart utan kompilering, första bildrutan | 1 476 ms (1 289–1 749) | 1 429 ms |
| Kallstart utan kompilering, Idag färdig | 3 676 ms (3 421–3 984) | 3 347 ms |

Svep i receptlistan: `frameDurationCpuMs` P50 93 ms, P90 149 ms, P99 264 ms; `frameOverrunMs`
P50 117 ms, P90 197 ms, P99 321 ms (0.3.0: 94/162/349 och 117/217/430 ms). Första bildrutan har
inte blivit långsammare (inom några procent, långt inom spridningen mellan iterationerna). Idag
färdig är 6–10 % långsammare: Idag läser nu också Kan laga nu och Går ut snart (demoläget har ett
skafferi), och skillnaden är mindre än spridningen. ML Kit och Anthropic-SDK:n laddas inte vid
start (bara när en skanner eller foto av kylen öppnas). Profilen förnyades i samma ändring (39 740
regler, 9 258 för Tandems egna klasser; 0.3.0:s hade 38 082 / 7 701) och igen i
kompletteringen (se ovan).

<details><summary>0.3.0-mätningen (2026-10-26)</summary>

Körning 40306538195 på 0.3.0:s integrationsgren, jämförd med `main` 82d8664 (40296698566) och
0.2.0 (40031229148): med profil 1 808 / 3 884 ms (main 1 947 / 3 817, 0.2.0 1 875 / 4 457), utan
kompilering 1 429 / 3 347 ms (main 1 350 / 3 047, 0.2.0 1 495 / 3 448).
</details>

**Emulatorns siffror är bara en trend** (programvaru-GPU, 2 vCPU, delad löpare). Kravet i plan
§10 (kallstart under 1,5 s) mäts på telefonen: appen mäter själv sin kallstart och visar den
senaste under **Mer → Diagnostik** (`DiagnosticsRepository.recordColdStart`).

### CI-tid

Gradle-cachen skrivs bara av `main`; emulatorjobben bygger först och stoppar Gradle innan
emulatorn startar; `smoke.yml` hoppar över ändringar som inte når appen; kontraktsmatrisen på
push kör 2.6.13 och 2.7.1 (Fas 2); benchmark och bevakning körs schemalagt, inte vid varje push.
<!-- /Fas 1b ci -->

## Release-röktest

Enhetstester och Robolectric kör **ominifierad** kod och kan inte se fel i R8:s keep-regler.
v0.0.1 kraschade därför på första inloggningen trots grönt CI (se nedan). Röktestet kör i stället
den kod som skickas:

- **Appen:** `:app:assembleSideloadMinified` (build type `minified`, se Byggvarianter).
- **Testet:** modulen `:smoke` (`com.android.test`, `targetProjectPath = ":app"`,
  självinstrumenterande). En UiAutomator-test i svart låda: den känner inga appklasser, bara
  texterna på skärmen (engelska: testappens språk sätts före varje test, se "På en egen telefon"),
  så obfuskeringen spelar ingen roll.
- **Servern:** en falsk Tandoor i test-APK:n (MockWebServer över HTTPS på `localhost`) som svarar
  med de sanerade 2.6.13-fixturerna i `api-schema/fixtures/2.6.13` (server-settings,
  api-token-auth, access-token, space/current, user-preference, user). Certifikatet utfärdas
  vid körning av en fast **test-CA** (`smoke/src/main/assets/tandem-smoke-test-ca.pem`, med
  privat nyckel – publik, bara för test). Bara `minified` litar på den
  (`app/src/minified/res/xml/network_security_config.xml` + `res/raw/tandem_smoke_test_ca.pem`);
  `debug` och `release` är oförändrade.
- **Täcker:** intro (välkommen → serveradress → användarnamn/lösenord → Logga in) till skalet och
  "Tandoor 2.6.13" under Mer, med visningsnamn och space från servern (bevisar att
  user-preference och space avkodas, inte bara skickas); inloggning med inklistrad token (space,
  user-preference och token-listan måste nå servern); processdöd i bakgrunden (Navigation 3 sparar
  och läser tillbaka back stacken: Mer → Om Tandem, och Licenser → DM Sans, en nyckel med
  argument, `LicenseTextKey(BundledLicense)`, som återställs via `Companion`/`$$serializer` i
  stället för `INSTANCE`; licenstexten bevisar också att `assets/licenses` finns i APK:n);
  kallstart (kontot och den Tink/Keystore-krypterade token läses tillbaka); utloggning (enhetens
  token återkallas, en inklistrad token lämnas kvar). Utloggningens toast kontrolleras via
  tillgänglighetshändelser: "Logged out." kräver att DELETE:s 204 hanterades (`suspend fun ...:
  Unit`), annars hade appen sagt att token inte kunde återkallas.
- **Fas 1 (0.1.0, `Phase1SmokeTest`):** `FakeTandoor` svarar också på Fas 1-anropen med
  fixturerna i `fas1/`: `recipe/flat`, `recipe/` (synkens översikter, Idags karuseller efter
  frågeparametrarna och en sökning `query`, filtrerad på namn med vikta versaler och diakritiska
  tecken som Tandoors sökning), receptdetaljer, nyckelord, livsmedel, enheter, måltidstyper,
  matsedel, kokloggen, användarinställningar och `POST view-log/`. Den inspelade adressen
  `tandoor.example.com` byts mot den falska serverns egen, så receptbilder (`/media/...`, en
  genererad PNG) hämtas därifrån. Testet loggar in med lösenord, väntar ut den riktiga första
  synken, ser fixturrecepten i Recept, söker på "äppel" (bara Äppelkaka, lokalt och på servern),
  öppnar receptet (bilden laddad), ökar portionerna 8 → 9 och kräver exakt webbens mängd ur
  `scaling-golden.json` ("168.75 g" smör), väljer "Download for offline use", slår av nätet och
  kallstartar: flygplansläge (`cmd connectivity airplane-mode enable` från
  instrumenteringens shell, med `svc wifi/data disable` som reserv; testet kontrollerar via
  `ConnectivityManager` att inget standardnätverk finns kvar, tre sekunder i följd: på
  emulatorn försvinner wifi först och mobildata blir standardnätverk några hundra millisekunder
  innan radion också stängs). Ett sådant flimmer får inte heller ge nya anrop: receptlistan
  frågar inte servern igen om en sökning vars svar redan visas (bara ny text eller
  dra-för-att-uppdatera gör det). Loopback påverkas inte av
  flygplansläget, så `FakeTandoor.offline` stänger dessutom varje anslutning; testet kräver att
  inget `GET /api/recipe…` kom fram medan nätet var av. Offline: Offline-chippet, sökningen
  "Offline: searching recipes on this device", receptet med bild ur diskcachen och de sparade
  portionerna (9, "168.75 g"). Nätet slås alltid på igen av testets yttersta regel (efter att
  ett fel har fångats med nätet avslaget). Demotestet startar demoläget,
  kräver "Tonight" med middagen och dess bild på Idag, öppnar receptet (bild, ingrediensraden
  "600 g salmon fillet…" via radens beskrivning) och att den falska servern inte fick en enda begäran. Att en bild verkligen
  laddats syns utifrån genom testtaggen `recipe_image_loaded` (`RecipeImageTags` i `:core:ui`);
  appen exponerar testtaggar som resurs-id (`testTagsAsResourceId` i `TandemApp`).
- **Fas 1b (0.2.0, `Phase1bSmokeTest`, plan §10 "Klart när"):** `FakeTandoor` ger Shakshukas
  sista steg två korta tider i texten ("50 seconds", "55 seconds") och svarar `POST
  /api/cook-log/` med 201 och sparar kroppen. `offlineCookMode_twoTimersRingWhileLocked_klartIsSentOnceOnline`:
  inloggning och första synk, Shakshuka nedladdad, flygplansläge, "Start cooking" från receptet,
  båda stegen; den första timern visar frågan i sammanhanget och systemdialogen, och **först
  därefter** ger instrumenteringen `POST_NOTIFICATIONS` (`pm grant`; före testet återkallas den
  och dess flaggor rensas, som en ny installation); två timers samtidigt (två
  nedräkningsnotiser på `timer_ongoing`); rotation till liggande (två paneler, timrarna i
  sidopanelen) och tillbaka med samma steg och båda timrarna; strömknappen (`KEYCODE_SLEEP`).
  Båda larmen måste komma **medan skärmlåset är på**: två larmnotiser på `timer_alarm` med
  fullskärms-intent (sideload), ringtjänsten i förgrunden, fortfarande offline, larmaktiviteten
  "Time's up" på låsskärmen och skärmen påslagen. "Stop" på båda, "Done!" med 4 stjärnor och en
  kommentar offline (toasten "skickas när du är online"), inget skickat; nätet tillbaka och
  **exakt en** `POST /api/cook-log/` med recept, portioner, betyg, kommentar och `created_at`
  från när "Spara" trycktes. `demoMode_cookTonightWithATimer_klartStaysOnTheDevice`: demoläget,
  "Cook" på Ikväll, en timer med "Not now" (varningen "Notifications are off" syns), stäng
  kokläget, timerraden på Idag (`shell_timer_hud`) öppnar kokläget igen, Klart! sparas i demot
  och den falska servern får inte en enda begäran. `DeviceState` läser notiser
  (`dumpsys notification`), tjänster, skärm och skärmlås. Testets yttersta regel lämnar alltid
  enheten upplåst, i naturlig orientering och med nät.
- **Fas 2 (0.3.0, `Phase2SmokeTest`, plan §10 "Klart när"):** `FakeTandoor` har en
  tillståndsfull inköpslista (`FakeShoppingList`) och matsedel (`FakeMealPlan`), portade från
  `:core:sync`s testfakes och i de inspelade 2.6.13-formerna (fönsterregeln, `updated_after`,
  bulk som ignorerar okända id, 404 med Tandoors kropp, `addshopping`, Europe/Stockholm och
  naiva datum som Django läser dem). Båda börjar tomma, så Fas 1-testerna påverkas inte;
  varje 404-svar sparas i `notFound`. Testet kan spela "partnern" och "webben".
  `shoppingList_partnerCheckIn30s_twentyOfflineChanges_rowsDeletedElsewhereWithoutA404`: 24
  rader på servern, inloggning; (c) partnern bockar av en rad medan listan är öppen och appen
  visar det inom 30 s ("1 of 24 checked"); (a) flygplansläge och 20 ändringar (fem nya varor
  på en gång, en av dem bockad, bocka och ångra, ta bort en ny vara, köp senare på en ny och en
  gammal, ta bort en gammal, ny vara + bocka, ändrad mängd, fem avbockningar), nätet tillbaka
  och serverns lista måste bli exakt den väntade med fem `POST` (den borttagna nya varan
  skickas aldrig); (b) flygplansläge igen, en hel gång bockad ("Check all"), fem köp senare och
  fem borttagna, partnern raderar alla 15 på servern, nätet tillbaka: outboxen töms (ingen
  "waiting to sync" kvar), inget anrop gäller de raderade raderna och **inget svar var 404**.
  `mealPlan_webMealOnItsDay_appMealArrivesWithItsDate_shopForTheWeekWithoutDuplicates`: (d) en
  måltid planerad "på webben" 00:30 servertid (dagen innan i UTC) står under rätt dag i Veckan
  (`day:<datum>` som resurs-id), och en måltid planerad i appen med "Put the ingredients on the
  shopping list" når servern med vald dag och `addshopping`; (e) Handla för veckan med
  `mealplan_autoadd_shopping` av (appen lägger webbmåltidens ingredienser på listan en gång,
  andra gången: "Everything planned on these days is already on the list.") och på (servern
  lade själv till en annan webbmåltids och appmåltidens rader): en listrecept per måltid,
  inga dubbla rader (samma listrecept, vara och enhet) och inga 404; (f, komplettering)
  Veckans flyttark: måltidskortets TalkBack-åtgärd "Move", morgondagens dagchip och "Move" i
  arket (tillgänglighetsåtgärder) flyttar webbens lunch till i morgon med en `PATCH` och utan 404.
  `Phase2AccountsSmokeTest.recipeSheet_addAccount_switchKeepsEachListAndItsUnsentChanges`
  (komplettering, kontots och integrationens öppna punkt; regler och liststeg delas med
  `Phase2SmokeTest` i `Phase2SmokeBase`): (g) "Add to shopping list" i svamppastans recept och
  arkets "Add n items to the shopping list" (tillgänglighetsåtgärder; knappen står fast under
  arkets rullande rader) ger ett listrecept med rader på servern; (h) en andra `FakeTandoor` (`second`, egen port och
  lista) läggs till under More → Accounts and servers → Add account: Handla visar dess lista
  och inte den förstas; i flygplansläge läggs "bröd" till där; byte tillbaka till det första
  kontot visar dess egen lista utan väntande ändringar medan kontosidan säger "1 change waiting
  to be sent" om det andra; med nät och det första kontot aktivt skickas ingenting (15 s);
  efter byte tillbaka hamnar "bröd" på den andra servern och aldrig på den första, utan 404.
- **Hushållet (Fas S, rester, `Phase2HouseholdSmokeTest`):** `FakeTandoor.household` (på som
  standard, alla röktester körs alltså i ett hushåll) låter `user-space/all_personal/` svara med
  hushållet ur inspelningarna, `user-space/` med adminlistan (`fas2/user-space-list-admin`) och
  `user/` med två användare. I ett hushåll säger Handla "Shared with contract-reader" och visar
  ingen hushållsvarning; utan hushåll (`household = false`, som inspelat, hushållsinställningen
  inte klar) visar Handla "You are not in a household" direkt efter första synken och inget
  "Shared with".
- **Fas S (0.4.0, plan §10 Fas S "Klart när"):** `FakeTandoor` har ett tillståndsfullt skafferi
  (`FakePantry`, portad från `core:sync`s `FakePantryTandoor`: platser, poster, `FOOD_ALIAS`,
  `food/batch_update/`, `POST food/`) som räknar ut `recipe?makenow=N` som Tandoor (har hemma eller
  en post med mängd > 0 i hushållet; ett recept utan livsmedel är alltid med), och nyckelord
  (`FakeDrinks`, portad från `FakeDrinkTandoor`: get-or-create, `move`, PATCH som ersätter hela
  listan, och med `drinks.enabled` drycken "Rioja Exempel" med `Dryck > Vin`). Livsmedlen bär
  skafferiets "har hemma". `PhaseSPantrySmokeTest`: (a) Kan laga nu: servern har 14 livsmedel
  hemma och potatis i kylen som går ut i morgon; flikarna räknar exakt serverns grupper, Rårakor
  och Grönsakssoppa (potatisen) står före Shakshuka och svamppastan, raderna säger vad som saknas,
  och "Add what is missing to the list" ger ett ark med exakt "Add 2 items" och en listrecept med
  bara vispgrädde och parmesan på servern; (b) offline läggs mjölk till för hand och markeras
  "Used up" (tillgänglighetsåtgärden): med nät kommer **ett** `POST /api/inventory-entry/` med
  mängd 0 i kylen och ingen PATCH/DELETE. `PhaseSScanSmokeTest` (ML Kit, bundlade modeller, under
  R8): (c) ett syntetiskt kvitto (PASTA, PARMESAN, VISPGRÄDDE, TOTALT, KORT) läggs i galleriet
  (`Gallery`: testets egen bild i MediaStore, borttagen efteråt; röktestets skärmbilder ligger i en
  mapp med `.nomedia`) och väljs i systemets bildväljare; texten läses i telefonen, granskas och
  sparas som poster (minst pasta och parmesan, ingen kortrad); (d) en syntetisk EAN-13 i GS1:s
  spärrade 20-serie väljs ur galleriet, slås upp i `FakeOpenFoodFacts` (fast adress
  `https://localhost:47654/`, bara i byggtypen `minified`, se "Integration av Fas S") med bara
  koden och fältlistan, Tandems User-Agent och utan token eller kaka; produktnamnet föreslår
  "parmesan", och "Put in Fridge" ger ett `FOOD_ALIAS` (koden → parmesan) och en post i kylen.
  `PhaseSDrinkSmokeTest` (e): drycken kopplas offline till svamppastan i väljaren, partnern lägger
  under tiden till nyckelordet "Snabbt" på webben; med nät läser appen receptet på nytt och
  PATCHar hela listan, så Pasta, Vegetariskt, Snabbt och "Rioja Exempel" finns kvar, nyckelordet
  ligger under "Passar med" (flyttat, eftersom POST struntar i `parent`) och drycken bär det
  också. `PhaseSAiSmokeTest` (f): Claude med den falska nyckeln och `FakeTandoor`s adress som egen
  bas-URL; Hemmas "Fridge photo (experimental)" visar först varningen, ett syntetiskt foto ur
  galleriet går genom SDK:ns `beta().messages().create` (JPEG i base64, JSON-schema, betahuvudet
  för reservmodellen) till `FakeAnthropic`, som svarar med tre varor; granskningen öppnas utan att
  något sparats, den osäkra raden (0,3) är överhoppad, och "Save 2 items in the pantry" ger mjölk
  och smör men inget alias. Kompletteringen (g): Gemini och OpenAI på samma sätt mot
  `FakeAiServices` på `FakeTandoor`s server (egen bas-URL `…/gemini/v1beta` och `…/openai/v1`):
  "Test the key" (`models/gemini-2.5-flash-lite`, `models/gpt-5-nano`) och ett kylfoto genom
  `core:ai`s egna REST-klienter under R8 (`generateContent` med `inlineData` och svarsschema,
  `responses` med `input_image` och strikt JSON-schema), bara AI-nyckeln i begäran (ingen Tandoor-
  token, ingen kaka), granskningen och "Save 2 items"; (h) Ny dryck: "Cava Exempel" med typen Wine
  och en syntetisk bild ur galleriet blir `POST /api/recipe/` med `steps: []`, `internal: true`
  och nyckelordet Dryck, och sedan `PUT /api/recipe/{id}/image/` med en JPEG-del `image`
  (multipart). Röktestet hittade en R8-bugg: DTO:er som bara är en suspend-funktions
  returtyp (`KeywordMoveDto`, `RecipeImageDto`) togs bort, så kopplingen aldrig flyttade sitt
  nyckelord (se `core/network/consumer-rules.pro`); mappningssteget kontrollerar nu alla DTO:er.
  `smoke.yml` kan köras för hand med bara vissa testklasser (`tests`), push och `main` kör allt.
- **Fas 4 (0.6.0, `Phase4SmokeTest`, plan §10 Fas 4 "Klart när"):** (a) två recept: Shakshuka och
  svamppastan (`FakeTandoor.timerTexts` ger den en timer i sista steget) som flikar, en timer i
  vardera, båda med receptets namn på timerkorten från båda flikarna, låst skärm, två larm på
  `timer_alarm` med `EXTRA_SUB_TEXT` = receptet, "Stop" på båda, processdöd (båda flikarna tillbaka
  på sina steg), ✕ stänger det visade receptet och "Klart!" på det andra skickar **en** koklogg för
  det receptet. (b) Utgångsnotisen: en post i kylen som går ut i morgon; morgonkontrollen är
  periodiskt arbete med första körning kl. 08 och WorkManager vägrar köra det tidigare (också
  `cmd jobscheduler run`), så byggtypen `minified`, och bara den, har `SmokeWorkerReceiver`
  (`app/src/minified`, skyddad av `DUMP`, bara skalet kan sända) som kör **samma arbetarklass** en
  gång genom Hilts fabrik och svarar med resultatet (`am broadcast` → `data="SUCCEEDED"`). Testet
  ställer emulatorn i den tidszon där klockan är ungefär 12 (`cmd alarm set-timezone`, nattspärren
  21–07, återställs efteråt). Inställningen av: ingen notis; på: exakt en på `meal_reminders`, id
  1301, med varans namn; en körning till ändrar inget. (c) Snabb push utan krok i appen: test-APK:n
  deklarerar `FakeDistributorReceiver` och är emulatorns enda UnifiedPush-distributör
  (`FakeDistributor`: REGISTER → NEW_ENDPOINT, MESSAGE, MESSAGE_ACK), och `FakeTandoor` svarar som
  push-tjänsten (`FakePushService`, `/v1/info|register|unregister|test`, krypterar enligt RFC 8291
  med appens nycklar). "Send test notification" måste ge notisen 1251 på `shopping`: bara ett
  dekrypterat meddelande bär registreringens id, så det bevisar Tink och connectorns nycklar under
  R8 (en väckning som inte går att läsa synkar ändå). Sedan dödas processen, partnern lägger till en
  vara, tjänsten väcker: broadcasten startar appen, `PushSyncWorker` läser listan och list-notisen
  1201 med varan kommer inom 60 s. "Turn off" tar bort telefonen hos tjänsten och distributören.
  (d) "Suggest the week's meals" på nästa vecka med nyckelordet "Vardag" (sju av recepten): sju
  middagar på sju dagar i rad på servern, sju olika recept, exakt nyckelordets. (e) Sidläsaren:
  länken delas med `ACTION_SEND`, `recipe-from-source` nekar `{url}` (inspelat 400), WebView:n läser
  `/blockerad-sida` från `FakeTandoor` över HTTPS (test-CA:n gäller också WebView), `{url, data}` med
  JSON-LD ger det inspelade receptet, "Open in the editor" visar utkastet och inget sparas. (f)
  Demoläget: två recept, veckoförslag sparade i demot och snabb push som säger varför den saknas,
  utan en enda begäran.
- **Fas 4 komplettering 3:** `Phase3SmokeTest` väljer en stegfil i systemets filväljare (`Downloads`,
  DocumentsUI) och delar ett recept (`FakeTandoor` svarar med fixturen `fas4/share/lank`, och
  delningsarket måste öppnas efter exakt en begäran). `Phase4SmokeTest` dödar processen efter
  AI-notisen. Se "Fas 4 komplettering 3".
- **Fas 5, bana kok (0.7.0, `Phase5KokSmokeTest`, demoläget, inte en enda begäran):** (a) köksskärmen
  öppnas från Idags "Kitchen display" och från Mer, visar kvällens middag, "Cook" öppnar kokläget
  ovanpå och bakåt kommer tillbaka; (b) handsfree slås på i kokläget (arkets brytare,
  `cook:handsfree-switch`) och riktiga volymknappar (`pressKeyCode(KEYCODE_VOLUME_DOWN/UP)`) byter
  steg 1 → 2 → 3 → 2; avstängt byter de inte steg; (c) demots kladdkaka (24 cm) i 20 cm form: "Scaled
  for a 20 cm tin (× 0.69)", 100 g smör blir "69 g butter" och kokläget från receptet har samma form.
  Rösten och uppläsningen kan inte provas på emulatorn (ingen igenkänning i telefonen).
- **Fas 5, integration (0.7.0, `Phase5IntegrationSmokeTest`):** (a) i demoläget, utan en enda
  begäran: handsfree från Mer → Cook mode and timers, kokläget från köksskärmens "Cook" byter steg med
  volymknapparna, en timer i vart och ett av två recept och båda på köksskärmen med sitt recept; (b)
  inloggad: butiksläget öppnat från rutnätet har den sammanslagna raden och bockar av båda posterna i
  en bulk. Se "Integration av Fas 5 (0.7.0)".
- **Fas 3 (0.5.0, `Phase3SmokeTest`, tillagd i granskningen av Fas 4):** det Fas 3 lade till hade
  aldrig körts minifierat. `FakeRecipeEdits` (`FakeTandoor.recipeEdits`, med `enabled` före
  inloggningen) svarar som Tandoor på redigerarens skrivningar, och en ändring läses tillbaka, också
  i synkens listor. (a) Nytt recept i redigeraren med ett steg och raden "2 dl cream, cold": `POST
  /api/recipe/` genom outboxen med hela receptet (livsmedel, enhet, mängd, anteckning), receptet
  öppnas under serverns id, "Delete" ger `DELETE`. (b) Svamppastans första steg ändras: `PATCH` efter
  den färska läsningen, alla tre stegen med sina id, nyckelorden med namn, och detaljen visar svaret;
  "Remove the picture" ger `PUT /api/recipe/2/image/` med tomt `image_url`. (c)
  Snabbinställningsrutan och genvägarna: `dumpsys shortcut` har genvägarna,
  `AppOpenIntents`-intenten öppnar Veckan, Importera recept och Handla med lägg till-panelen, och
  `cmd statusbar add-tile`/`click-tile` från hemskärmen startar `ShoppingTileService`, som öppnar
  Handla. (d) Widgeten på riktigt: `WidgetHost` är en liten startskärm i test-APK:n (`appwidget
  grantbind`, som Androids egna CTS-tester) som binder `ShoppingListWidgetReceiver`, så att
  mottagaren, `provideGlance` och Hilts entry point körs som på en telefon; raden klickas i vyn som
  RemoteViews blev och avbockningen ska nå servern genom `CheckEntryAction`, som Glance skapar med
  reflektion. Det är det fel som granskningen hittade (konstruktorn saknades i varje R8-bygge).
  Glance lägger klicket på en ram runt raden och beskrivningen på raden, så `click` går uppåt till
  närmaste vy med en lyssnare. (e) Fota recept från galleriet: `Gallery.recipe()` genom ML Kits
  textmodell, skalets väg in i Importera recept, utkastet i redigeraren, inget skickat. `smoke.yml`
  kontrollerar dessutom i mappningen att widgetarnas mottagare, rutan, `CheckEntryAction` och
  `WidgetEntryPoint` finns kvar, så att ett fel säger vilken klass som försvann. Bilden i
  `Gallery.recipe()` är tryckt text; widgeten "I dag" och larmen från den körs inte här.
- **Stabilitet:** på CI-emulatorn försvinner ett tryck ibland medan en skärm fortfarande landar.
  `TandemApp.tapUntil(text, expected)` trycker igen (högst tre gånger, bara medan knappen finns
  kvar) tills målskärmen syns, och `findInList` söker åt båda hållen där en skärm behåller sitt
  rullningsläge (Mer). 0.2.0 krävde tre gröna körningar i rad på samma commit, och 0.3.0 likaså.
  Fas 2: knappar i bottenark (lägg till, redigera, Planera måltid) styrs med
  tillgänglighetsåtgärder i stället för tryck (`TandemApp.appNodes`, `clickNodeWithText`,
  `setNodeText`, `imeEnter`): noderna läses direkt från tillgänglighetstjänsten, också de som
  Compose rapporterar som ej synliga (en knapp under tangentbordet eller utanför arkets
  rullning, som UiAutomator utelämnar). Ett tryck mot tangentbordets "Done" eller en dold knapp
  kunde annars träffa arkets skrim och stänga arket utan att lägga till. "Tillagt" betyder att
  arket är öppet och fältet tömts (ViewModel tömmer det först efter ett lyckat tillägg).
  Kontroller av att skärmen bytt använder resurs-id (`week:agenda`, `week-shopping:list`), inte
  att en rubrik rullat bort.
- **CI:** `smoke.yml` bygger båda APK:erna, stoppar Gradle, startar en emulator (API 37 sedan
  Fas 5 sdk37, tidigare 36; `google_apis`, x86_64, KVM) med `reactivecircus/android-emulator-runner` och kör
  `scripts/ci/smoke-run.sh`. Steget fallerar om ett test fallerar, om appen kraschar, om ingen
  av `core:sync`s WorkManager-arbetare blev klar (`Worker result SUCCESS` för
  `casa.moller.tandem.core.sync.work.*` i appens logcat, `workers.txt`: Hilt-fabriken och
  klassnamnen fungerar under R8) **eller** om appens processer loggade
  `ClassNotFoundException`, `NoClassDefFoundError`, `NoSuchMethodError`/`-Exception`,
  `NoSuchFieldError` eller WorkManagers "Could not instantiate/create Worker"
  (`missing-classes.txt`), även om appen fångade felet. CI-loggen listar arbetarnas resultat och
  den falska serverns begäranden.
  Ett separat steg kontrollerar att **varje** gränssnitt som deklareras under
  `core/network/.../api/` (alla underpaket) finns i mappningsfilen och inte är
  `R8$$REMOVED$$CLASS`, och att `AuthService.login` och `TokenAuthRequestDto` finns kvar. Vid fel laddas artefakten `smoke-results` upp: hela logcat, kraschen som den
  ser ut på en telefon (`crash.txt`) och **retracad** med byggets mappningsfil
  (`crash-retraced.txt`, R8:s egen `Retrace` ur Gradle-cachen), skärmbilder och
  UiAutomator-dumpar per steg, samt mappningsfilen. Den retracade kraschen står också i
  jobbets sammanfattning.
- Kör det manuellt: Actions → *Release smoke test* → *Run workflow*. Aldrig på servern: det kräver
  en emulator.
- **Två emulatorer (Fas 5, integration-08, 0.8.0).** Med 46 tester tog det enda emulatorjobbet 44
  minuter av 50 (en gång 49 min 50 s). Sedan dess bygger jobbet `build` ("Build and check the
  minified app", högst 30 min) båda APK:erna en gång, kör mappnings- och manifestkontrollerna och
  lämnar APK:erna och mappningsfilen som artefakten `smoke-apks` (en dag). Två emulatorjobb
  (`smoke`, matris `shard` 1 och 2, högst 40 min vardera, `fail-fast: false`) laddar ner dem och kör
  `smoke-run.sh` parallellt: shard 1 kör klasserna i `SHARD_1_CLASSES` (`-e class`: Phase2,
  Phase4, Phase1b, Phase2Accounts och ReleaseSmokeTest, ungefär 980 s; sedan 0.9.0 också
  Phase5TillHandsSmokeTest), shard 2 alla andra
  (`-e notClass`, ungefär 980 s), så en **ny** testklass hamnar i shard 2 utan att någon lista
  ändras. Delningen är räknad på klassernas tider på main (körning 43583033962: tidsstämpeln på
  varje klassrad i loggen är när klassen var klar); flytta en klass mellan listorna om ena halvan
  blir mycket längre. Båda jobben kräver en klar `core:sync`-arbetare (båda halvorna loggar in).
  En körning för hand med `tests` kör de klasserna i shard 1; shard 2 hoppar då över emulatorn.
  `release.yml` läser `ran` = matrisjobbets resultat, som bara är `success` när båda gick igenom.
  Vid fel heter artefakterna `smoke-results-1`/`smoke-results-2` (och `smoke-mapping` om bygget
  fallerade); retracingen använder SDK:ns `retrace`, eftersom emulatorjobben inte har Gradle-cachen.

### På en egen telefon (enhetstestet 2026-11-14, T1)

Röktestet går att köra på en riktig telefon med Android 14 eller senare, också på svenska och på en
Samsung, utan att ändra koden:

- **APK:erna:** bygg dem på en egen dator med `./gradlew :app:assembleSideloadMinified
  :smoke:assembleMinified`, eller hämta artefakten `smoke-apks` från en körning av *Release smoke
  test* (`gh run download <id> -n smoke-apks`, sparas en dag). Aldrig på servern.
- **Installera och kör** med USB-felsökning påslagen:

  ```bash
  adb install -r app/build/outputs/apk/sideload/minified/*.apk
  adb install -r smoke/build/outputs/apk/minified/*.apk
  adb shell am instrument -w -e class casa.moller.tandem.smoke.Phase5KokSmokeTest \
    casa.moller.tandem.smoke/androidx.test.runner.AndroidJUnitRunner
  ```

  Flera klasser skiljs med komma; utan `-e class` körs alla (en halvtimme eller mer). Använd inte
  `scripts/ci/smoke-run.sh` på en egen telefon: det är gjort för CI-emulatorn och ändrar två globala
  inställningar (`hide_error_dialogs`, `show_ime_with_hard_keyboard`).
- **Servern är falsk:** testet startar en Tandoor-attrapp i test-APK:n (`FakeTandoor`, HTTPS på
  `localhost` med de sanerade 2.6.13-fixturerna och en test-CA som bara byggtypen `minified` litar
  på). AI-tjänsten, push-tjänsten och Open Food Facts är också attrapper i processen, så ingen
  riktig server kontaktas och inga riktiga konton behövs.
- **Vad som ändras på telefonen:** testappen `casa.moller.tandem.minified` är ett eget paket; en
  installerad Tandem rörs inte. Före varje test rensas testappen (`pm clear`) och dess språk sätts
  till engelska (`cmd locale set-app-locales casa.moller.tandem.minified --locales en-US`, eftersom
  `pm clear` glömmer det och testerna läser engelska texter); telefonens eget språk ändras inte.
  Testerna ger och tar testappens behörigheter (notiser, plats, kalender), slår flygplansläge, wifi
  och mobildata av och på, släcker och låser skärmen, vrider skärmen och trycker på
  volymknapparna. Testets yttersta regel lämnar telefonen upplåst, i naturlig orientering och med
  nät. Testbilder och en testfil läggs i galleriet och i Hämtade filer och tas bort efter testet.
- **Det testet klarar av själv:** Samsungs batteritips efter första synken ("A tip for Samsung
  phones") trycks bort (`TandemApp.waitForShellAfterIntro`); köksskärmens test rullar till kvällens
  middag när frukost och lunch fyller en liten skärm; systemets foto- och filväljare (som följer
  telefonens språk) känns igen på engelska och svenska (de svenska namnen är inte provade på en
  telefon än).
- **Krav:** skärmlås utan kod (svep eller inget) medan testerna körs. Larmtesterna låser skärmen och
  låser upp den med `wm dismiss-keyguard`, som inte går förbi en pinkod.
- **Städa efteråt:** `adb uninstall casa.moller.tandem.minified` och `adb uninstall
  casa.moller.tandem.smoke`. Stoppas kalendertestet mitt i kan kalendern "Tandem – matsedel" bli
  kvar på telefonen; testet slår annars av den, vilket tar bort den.

### v0.0.1: varför inloggningen kraschade

Retrofit skapar tjänsterna (`AuthService`, `UserService`, `SpaceService`, `ServerService`) med
`java.lang.reflect.Proxy`, så R8 ser ingen klass som implementerar dem. I full mode betyder det
för R8 att gränssnittet inte har några instanser: `retrofit.create(X::class.java) as X` kan bara
lyckas för `null`. Retrofits egen regel (`-if interface * { @retrofit2.http.* <methods>; }
-keep,allowobfuscation interface <1>`) skyddar ett gränssnitt bara så länge minst en av dess
annoterade metoder lever. `ServerService.serverSettings()` anropas aldrig (proben använder rå
OkHttp), så R8 tog bort metoden, regeln slutade gälla och R8 skrev om typkonverteringen i
`TandoorApiFactory.create()` till ett ovillkorligt `throw ClassCastException()`. Allt efter
`create()` i inloggningen blev död kod (därför saknades `AuthService.login` och
`TokenAuthRequestDto` i mappningsfilen), och undantaget kastades utanför `apiCall` och kraschade
appen från `viewModelScope` innan någon begäran skickades. Rättningen är regeln i
`core/network/consumer-rules.pro`, som behåller **alla** gränssnitt i `core.network.api` och dess
underpaket (`api.**`, oavsett namn) oavsett vilka metoder som används. (0.0.2 vidgade den från
`api.*Service`: en `RecipeApi` eller `api.recipes.X` som kopplas in i `TandoorApi` innan någon
funktion anropar den hade annars upprepat felet. `TandoorApiServicesTest` kontrollerar att
`TandoorApi`s tjänster ligger i paketet och att regeln finns.) Retrofit-tjänster hör hemma i det
paketet och ingen annanstans. Dessutom gör `catchingUnexpected` (core:model) och `apiCall`
att ett oväntat fel i inloggningen visar det allmänna felet i stället för att döda appen
(aldrig `CancellationException` eller `VirtualMachineError`).

Felinformation ("Visa detaljer", `TandemError.Unknown`, kraschloggen) använder
**fullständiga** klassnamn (`javaClass.name`), aldrig `simpleName`: R8 döper om app- och
biblioteksklasser, och bara ett fullständigt namn som `fe1` kan retracas entydigt med releasens
mappningsfil. Av samma skäl jämför koden aldrig klassnamn som strängar
(`ErrorClassifier.decodeDetail` använder `is MissingFieldException`).

Röktestets första körningar hittade också en latent bugg: `ServerProbe` läste svarskroppen på
huvudtråden (proben startas från `viewModelScope`). Android kastar då
`NetworkOnMainThreadException`, som blev "Det här ser inte ut som Tandoor" (`NOT_JSON`). Mot en
riktig server ligger den lilla kroppen oftast redan i OkHttps buffert, så felet syntes bara
ibland. Kroppen läses nu på `Dispatchers.IO`.

## Kraschlogg

`TandemApplication.attachBaseContext` installerar först av allt en `CrashLogHandler`
(core:common) som standardhanterare för ofångade undantag. Vid en krasch skriver den en liten
textfil i `noBackupFilesDir/crash-logs/` (bara de tre senaste sparas) och lämnar sedan över till
den tidigare hanteraren (plattformens, som loggar och avslutar processen). Loggen har appversion,
versionCode, build type, distribution, Android-version och enhetsmodell, och stackspåret med
klassnamn och rader. Varje undantagsmeddelande och trådnamnet tvättas (`CrashLogFormatter.redact`):
URL:er (med eller utan inloggningsuppgifter), token (`tda_…`, `Bearer …`, långa slumpsträngar),
e-post, citerade värden, JSON-kroppar och `nyckel=värde` för lösenord/token/användarnamn tas
bort. Hanteraren kan inte krascha eller loopa: skrivningen fångar allt, bara processens första
krasch skrivs, och den tidigare hanteraren anropas alltid.

Vid nästa start visar välkomststeget och Mer kortet *Tandem kraschade förra gången* med *Visa*,
*Kopiera*, *Dela* (systemets delningsdialog, `ACTION_SEND` text/plain) och *Ta bort*. Ingenting
skickas automatiskt. Obfuskerade namn i en delad logg från ett release-bygge går att översätta
med releasens mappningsfil (`retrace`).

<!-- Fas 1 network -->
## Nätverk (`:core:network`, Fas 1)

Allt som pratar HTTP med Tandoor. Repositories och synken (`core:data`, `core:sync`) använder
det; features aldrig (`checkModuleGraph`).

- **DTO:er** (`dto/`): toleranta enligt plan 3.6: `TandoorJson` (`ignoreUnknownKeys`,
  `explicitNulls = false`, `coerceInputValues`), standardvärde på varje fält, enum-värden som
  `String`, okända eller otypade former som `JsonElement` (näring, `properties`,
  `food_properties`, ingrediensernas `conversions`, `step_recipe_data`). Fas 1:
  `RecipeFlatDto`, `RecipeOverviewDto`, `RecipeDto` (`StepDto`, `IngredientDto`, `FoodDto`,
  `UnitDto`, `KeywordDto`), `MealPlanDto`, `MealTypeDto`, `RecipeBookDto`,
  `RecipeBookEntryDto`, `CookLogDto`, `ViewLogDto`, `ShareLinkDto`, hela `UserPreferenceDto`,
  utökad `SpaceDto` och `PageDto<T>` (DRF-sidor). Datum är råa strängar; tolka med
  `TandoorDates`.
- **Tjänster** (`api/`, Retrofit, alla gränssnitt under `core.network.api` så att R8-regeln
  täcker dem): `TandoorApi.recipes` (`flat`, `list`, `recipe`, `recipeJson`),
  `taxonomy` (nyckelord, livsmedel, enheter, måltidstyper, böcker; `page_size` 200),
  `mealPlans`, `preferences` och `logs`. Receptsök via `RecipeListQuery` och
  `RecipeService.list(query, page)`: listparametrar upprepas, datum skickas som rena datum
  (med klockslag svarar 2.6.13 med 500), `page_size` högst 100, och `RecipeSortOrder` saknar
  `times_cooked` (500).
- **Paginering**: `Paginator.fetchAll { page -> … }` läser bara sidnumret ur `next` och
  begär nästa sida med samma anrop mot kontots bas-URL. Värd, sökväg och övriga parametrar i
  länken används aldrig (proxyn bygger den, och en fientlig server kan peka vart som helst).
  Högst 100 sidor, sidnumret måste öka och avbrott kontrolleras före varje sida.
  `PagedResult.complete` är `false` om listan avbröts; då får synken inte tolka saknade poster
  som raderade.
- **Versioner och kapabiliteter** (`capabilities/`): `TandoorVersionTable` har de testade
  versionerna (2.6.0–2.6.15 och 2.7.1; 2.7.0 med flit inte, se "Tandoor-bevakning") och
  stödintervallet `>= 2.6.0 < 2.8.0`. `assess(version)` ger
  `ServerCompatibility` och en egen `writePolicy`: otestat inom intervallet ger säkert läge och
  pausad outbox, över intervallet stängs skrivningar av. `CapabilityResolver` bygger
  `Capabilities` av versionen och `space/current` (`ai_enabled`, `household_setup_completed`).
  Bara när versionen inte går att tolka görs högst 3 sonderingar mot list-endpoints
  (`page_size=1`). En okänd sökväg ger då 302 till inloggningen (2.6) eller 200 med webbappens
  HTML (2.7), inte 404. Varje fel utom en omdirigering stoppar sonderingen (HTML-vakten är ett
  fel). Sökvägarna står i `api-schema/used-endpoints.txt`.
- **Inloggning** (`auth/TandoorAuthenticator`): 2.6 loggar in med `api-token-auth`; från 2.7.0
  (och när `api-token-auth` svarar omdirigering, 404 eller 405) med allauth headless
  (`AllauthService`: `POST _allauth/app/v1/auth/login`, aldrig omförsök, 3 per minut och IP).
  Sessionen (`meta.session_token`) skapar enhetstoken (`createAccessTokenWithSession`,
  `X-Session-Token`) och loggas ut direkt (`DELETE _allauth/app/v1/auth/session`, svarar 401),
  innan enhetstoken används. 403 + JSON på token-skapandet efter en godkänd inloggning = konto
  utan space. 401 (ett steg till krävs) och 404/405 från allauth blir
  `TandoorAuthenticator.PASSWORD_LOGIN_UNAVAILABLE` → `DataProblem.PASSWORD_LOGIN_UNAVAILABLE`
  → "klistra in token i stället". R8-kontrollen i `smoke.yml` kräver båda inloggningarna.
- **Bilder** (`image/`): `TandoorImageClientFactory.create(baseUrl, tokenProvider)` ger en
  OkHttp-klient per konto för Coil (`OkHttpNetworkFetcherFactory(callFactory = { client })`).
  Token skickas bara till kontots origin och bassökväg, och OkHttp tar bort den vid en
  omdirigering till en annan värd. Bilderna har en egen dispatcher (3 per värd, 6 totalt) och
  egna token-buckets (8/s **per origin**, `PerOriginRateLimitInterceptor`, högst 64 origins), så de
  tar aldrig API:ts två platser. `ImageErrorBreakerInterceptor` pausar bilder från **ett origin**
  (schema, värd, port) i 5 min efter 5 svar med 400/403/404 därifrån inom 100 s (plan 4.1). Per origin
  sedan fix-09: inkorgens bilder från bloggar och CDN:er går genom samma Coil-pipeline och får aldrig
  pausa eller bromsa Tandoors bilder (`ImageClientTest`).
  `MediaUrls.resolve(baseUrl, image)` gör relativa sökvägar från `recipe/flat` absoluta och
  flyttar `http://…/media/…` från en proxy utan `X-Forwarded-Proto` till kontots bas-URL.
- **Tester** läser `api-schema/` på plats via systemegenskapen `tandem.apiSchemaDir` (satt i
  `core/network/build.gradle.kts`), utan kopior. `DtoFixturesTest` avkodar **varje** lyckat
  JSON-svar i `api-schema/fixtures/2.6.13` med sin DTO. Den kontrollerar också att alla fält
  stämmer med fixturen och att varje deklarerat fält finns i någon fixtur, vilket fångar
  felstavade `@SerialName`. En ny fixtur kräver en rad i testets routetabell eller ett skäl i
  `notModelled`; samma test går över `api-schema/fixtures/2.7.1` (2.7: allauth, decimaler).
  `UsedEndpointsTest` kräver att varje Retrofit-anrop står i `used-endpoints.txt` och att varje
  rad där finns i OpenAPI-schemat, utom allauths två (inte Tandoors schema; sviten prövar dem).
<!-- /Fas 1 network -->

## Demoinnehåll (`:core:data`, Fas 1)

Demoläget (plan 6.2) har inbyggd exempeldata i `core/data/src/main/assets/demo/` (se README.md
där): 14 egna recept på svenska och engelska, nyckelord, måltidstyper, en matsedel för
igår–nästa vecka, en kokhistorik (ger "Ofta lagade", "Inte lagat på länge" och betyg),
nyligen visade recept, två receptböcker, användarinställningar (bråk på) och 14 bilder.

- **Samma form som Tandoor 2.6.13.** Varje fil är ett riktigt API-svar (receptdetalj,
  listelement, matsedel osv.), så demosessioner går genom samma DTO → modell → entitet-mappning
  som en riktig server. `DemoContentTest` avkodar allt strikt med core:networks DTO:er och
  jämför nycklarna med fixturerna i `api-schema/fixtures/2.6.13/fas1/`.
- **`DemoContent`** (`casa.moller.tandem.core.data.demo`, en `@Singleton` via Hilt) läser
  filerna: `recipes(locale, today)`, `recipe(id, locale, today)`, `recipeJson(…)`,
  `recipeOverviews`, `recipeFlat`, `keywords`, `mealTypes`, `mealPlan(locale, today)`,
  `cookLog(today)`, `viewLog(today)`, `recipeBooks`, `recipeBookEntries`,
  `userPreferences(locale)`, `pinnedRecipeIds`, `imageUris`. Svenska för `sv`-locales, annars
  engelska. Bara en laddare: synken kopplar in den som datakälla för demosessioner.
- **Datum:** filerna är skrivna som om idag vore 2000-01-15 (`REFERENCE_DATE`, samma dag som
  fixturerna). `DemoContent` flyttar alla `created_at`, `updated_at`, `from_date`, `to_date`
  och `last_cooked` lika många dagar som det är till `today`. Resultatet är deterministiskt
  för ett givet datum.
- **Bilder** är `file:///android_asset/demo/images/<namn>.webp` (Coil läser dem ur APK:n). De
  är inga Tandoor-media-URL:er och får inte gå genom `MediaUrls.resolve`.
- **Ändra innehållet:** redigera `scripts/demo-content/demo_source.py` och kör
  `python3 scripts/demo-content/generate_demo_content.py` (JSON) och vid behov
  `python3 scripts/demo-content/build_images.py` (bilder; kräver Pillow med WebP och pycairo).
  Checka in både källan och resultatet. Testerna kräver bl.a. en timer i varje steg med tid
  (`TimerDetector`), samma struktur på båda språken, bilder på högst 70 kB och högst 1,2 MB
  totalt.
<!-- /Fas 1 demo -->

<!-- Fas 1 sync -->
## Synk och offline (`:core:sync`, Fas 1)

Room är den enda sanningskällan (plan 5.3). `:core:sync` implementerar alla Fas 1-gränssnitt i
`:core:data` och binder dem med Hilt (`di/SyncModule.kt`): `OfflineFirstRecipeRepository`,
`OfflineFirstHomeRepository`, `DefaultSyncRepository`, `DefaultPreferencesRepository`,
`DefaultServerStatusRepository`, `RoomPendingChangesExporter` (återställningsskärmens export),
`DefaultImportGate` och `DemoSeeder` (`DemoDataRepository`, "Återställ demodata"). Appen lägger
bara till `HiltWorkerFactory` (`TandemApplication` är `Configuration.Provider`, WorkManagers
standardinitierare är borttagen i manifestet) och anropar `SyncStarter.start()` i `onCreate`.

- **Aktiv källa:** `ActiveSourceProvider` gör sessionen till `ActiveSource`: `Remote` (riktig
  databas + kontots server), `Demo` (demodatabasen, aldrig nätverk) eller `None`. Alla flöden
  byter källa när sessionen ändras; varje rad har kontots `account_id`.
- **Synkkörning (`engine/SyncEngine`, plan 3.5):** serverkoll (bara i den periodiska synken;
  start/återupptagning kollar skalet) → små tabeller (nyckelord, livsmedel, enheter,
  måltidstyper, användarinställningar; högst 1/h vid start, var 6:e timme periodiskt) →
  receptindex `recipe/flat` (raderingar) och översikter `recipe/` med 100 per sida och
  `updatedon_gte` = senaste synkdag − 1 dag (allt vid första synken) → kokstatistik ur
  `cook-log` (antal, senast lagad och inloggade användarens eget snittbetyg avrundat som
  servern, eftersom listorna saknar betyg; allt i en transaktion, recept utan loggposter
  nollställs) → matsedel −14..+42 dagar och Idags karuseller (var 15:e minut, 2 min vid
  dra-för-att-uppdatera; steget delar lås med Idags egen uppdatering så att inget hämtas två
  gånger) → detaljer för fästa (äldre än 24 h), planerade (igår..+7) och nyligen visade recept,
  högst 40 per körning och 2 åt gången med paus → bilder för fästa, planerade och nyligen visade
  till diskcachen (bara laddade bilder bockas av; tillfälliga fel försöks igen nästa körning) →
  outboxen. Dra-för-att-uppdatera och första synken struntar i intervallen (utom de små
  tabellerna). En tid som ligger mer än 5 min i framtiden (klockan gick före) räknas som
  förfallen, och `updatedon_gte` blir aldrig senare än i dag − 1.
- **Skydd (`guard/SyncGuard`, plan 4.1):** alla anrop går genom `RemoteCaller`. 401 och 403 med
  Tandoors JSON-`detail` stoppar kontots anrop tills en ny token laddas (outboxen behålls), annan
  403 (brandvägg, proxy med egen JSON) pausar 5 min och dubblar upp till 1 h, 429 stoppar alla
  anrop till `Retry-After` (5 min utan rubrik, högst 1 h; utkorgen försöker inte igen själv),
  kretsbrytaren pausar bakgrundsanrop 5 min efter fler än 5 fel på
  60 s eller 5 svar 404/400 på 100 s, och en import (`ImportGate.whileImporting`) pausar
  bakgrunden. En JSON-403 på ett enskilt recept kontrolleras med ett billigt anrop innan den
  räknas som utloggning (annans privata recept ger också 403).
- **Detaljer (stale-while-revalidate):** `observeRecipe` visar den lagrade kopian direkt, hämtar
  om den är äldre än 5 minuter (online) och visar `refreshing`. 404 tar bort receptet lokalt
  (`isDeleted`). Rå JSON sparas i `recipe_detail`.
- **Outbox (`engine/OutboxSender`):** `VIEW_LOG` (`markViewed`, sammanslagen per recept) och från
  0.2.0 `COOK_LOG` ("Klart!", se "Koklogg" nedan). Säkert läge (otestad version) sätter raderna i
  PAUSED; 404 slängs, 400 blir FAILED, recept som inte längre finns skickas aldrig.
- **WorkManager (`work/`):** `tandem.sync.now` (`SyncWorker`, expedited, nätverkskrav; app-start,
  återupptagning, dra-för-att-uppdatera, kontobyte; en automatisk begäran medan en körning väntar
  eller pågår släpps (`KEEP`), dra-för-att-uppdatera ersätter den (`REPLACE`) så att användarens
  uppdatering alltid läser receptindexet; den ersatta körningen slutar med markören
  `SyncStop.CANCELLED`, inget fel), `tandem.sync.periodic`
  (`PeriodicSyncWorker`, 15 min, nätverk och ej låg batterinivå) och `tandem.sync.outbox`
  (`SyncOutboxWorker`, exponentiell backoff från 30 s). Taggar `tandem.sync` och
  `tandem.outbox`. Arbetarnas klassnamn skyddas mot R8 i `core/sync/consumer-rules.pro`. Den
  periodiska synkens första körning kommer en period efter inloggningen (introts `FIRST_SYNC`
  gör första synken; annars gjordes allt två gånger).
- **Versionsbyte (plan B18):** `AccountMirror` speglar kontot i `server_account`. När
  serverversionen skiljer sig från den sparade (aldrig vid första inloggningen) sänds
  `observeVersionChanges()` och en notis i kanalen "Server" (bara med `POST_NOTIFICATIONS`, som
  appen frågar efter först vid första timern i 0.2, och med kanalen påslagen). Kunde notisen
  inte visas och är den nya versionen testad sparar `AccountMirror` meddelandet i
  `AppSettings.versionNotice` (DataStore, så det överlever processdöd och hittas även när
  bakgrundssynken upptäckte bytet). `ServerStatusRepository.observeVersionNotice()` lämnar det
  bara för det aktiva kontot (aldrig i demoläget); skalet visar `ServerUpdatedBanner` ("Tandoor
  uppdaterades till 2.6.15", stängbar) och anropar `markVersionNoticeShown` direkt, så det visas
  en gång. En otestad version får inget eget meddelande: bannern för säkert läge räcker.
- **Utloggning:** ett konto som inte längre finns får alla sina rader borttagna, i alla tabeller
  och även rader med okända konto-id (ett svar som kom efter utloggningen; städas senast vid nästa
  appstart via `AccountDao.getStoredAccountIds`), och bildcachen töms (även efter "Rensa
  appdata"). Svar som kommer efter ett kontobyte skrivs inte. Ett utgånget token tar inte bort
  något (skalet visar "Logga in igen", som går att avbryta). Inloggning på ett riktigt konto
  tömmer demodatabasen. "Återställ demodata" under Mer i demoläget anropar
  `DemoDataRepository.resetDemoData()`. Byts appens språk i demoläget skrivs demodatan om på det
  nya språket direkt (`SyncStarter`, konfigurationsändring).
- **Bilder:** en enda Coil-`ImageLoader` (Coils singleton) med kontots bildklient från
  `:core:network` (token bara till kontots origin), 250 MB diskcache i `noBackupFilesDir` (töms
  vid utloggning, `image/ImageCache`), och `file:///android_asset/demo/...` för demobilderna.
- **Offline-chippet** i skalet visar "Offline" både när serverkollen inte nådde servern och när
  synken pausar för att nätet saknas (`SyncStatus.pause == OFFLINE`).
- **Tester** (Robolectric, Room på fil, ny databas per test, HTTPS-MockWebServer med fixturerna i
  `api-schema/fixtures/2.6.13/fas1`): indexradering (och att ett misslyckat index inte raderar
  något), `updatedon_gte`, intervall, SWR-ordning, högst 2 parallella detaljhämtningar,
  outboxens sammanslagning, 404-kretsbrytare, säkert läge, utloggning/kontoisolering,
  demoisolering och att alla demorecept på båda språken renderas utan trasiga mallar. Inte Room
  i minnet: om ett flöde avbryts mitt i databasens första öppning stänger Room anslutningen, och
  en ny `:memory:`-anslutning är en tom databas utan tabeller.
  `:smoke`s `FakeTandoor` svarar också på Fas 1-anropen så att första synken blir klar.
<!-- /Fas 1 sync -->

## Backup och nätverk

- `android:allowBackup="false"` och `data_extraction_rules.xml` undantar alla domäner från både
  molnbackup och överföring mellan enheter: token (Tink, nyckel i Keystore), inställningar och
  offlinecache stannar på enheten. Efter telefonbyte loggar man in igen.
- `network_security_config.xml`: ingen klartexttrafik; systemets och användarens installerade
  CA:er godtas (för självhostade servrar med egen CA), ingen certifikat-pinning.
