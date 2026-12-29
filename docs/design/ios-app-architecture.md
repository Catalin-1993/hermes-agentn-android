# Arhitectura aplicației iOS (Brain pentru iPhone)

Stare la 29 dec 2026. Propunere de aprobat; nu există încă niciun cod iOS. Analiza e făcută pe
`codex/termux-five-goals` (commit `c2810049`), pe planul `mobile-desktop-pairing-plan.md` și pe API-ul
gateway-ului din `gateway/platforms/api_server.py`.

## 1. Pe scurt

- Aplicația iPhone e un **client nativ SwiftUI**, cu același limbaj vizual și aceleași blocuri vizuale ca
  aplicația Android.
- **Faza întâi: conectat la Mac.** Agentul complet (unelte, terminal, sesiuni, rutine) rulează pe Mac, iar
  iPhone-ul îl folosește prin API-ul existent al gateway-ului, exact cum face deja modul Desktop din Android.
- **Mai târziu: mod local.** iPhone-ul vorbește direct cu providerii AI și are unelte iOS (Calendar,
  Mementouri, Library), ca să fie util și cu Mac-ul închis.
- Codul de logică stă într-un pachet Swift separat, fără interfață, testat automat. Interfața e subțire,
  deasupra lui.
- Tot ce se poate face fără Mac (cod, teste, build pentru simulator în GitHub Actions) începe acum, din cloud.
  Rularea pe iPhone și semnarea vin când lucrezi de pe laptop.

## 2. Ce limitează iOS, față de Android

| Pe Android | Pe iPhone | Ce facem |
|---|---|---|
| Runtime Python complet în aplicație (Chaquopy) | Python se poate încorpora, dar fără procese separate, fără terminal și fără cod descărcat (regula App Store 2.5.2) | Agentul complet rămâne pe Mac; local avem un agent nativ mai mic |
| Terminal, sandbox Linux (proot), pachete | Interzise | Doar prin Mac |
| Control UI prin accesibilitate, Tasker | Interzise | Scurtături iOS (App Intents, Siri) ca alternativă |
| Serviciu în fundal care ține conversația vie | Aplicația e suspendată la câteva secunde după ce iese din ecran | Rularea continuă pe Mac; la revenire, aplicația se reatașează la ea |
| Rutine programate pe telefon | Fundalul nu e garantat | Rutinele rulează pe Mac; iPhone-ul primește rezultatul |
| Instalare liberă a APK-ului | Doar semnat de Apple | Cablu + Xcode (gratuit, expiră în 7 zile) sau TestFlight (cont plătit) |
| Build pe Linux | Build doar pe macOS cu Xcode | GitHub Actions pe macOS; logica testată și pe Linux |

Concluzie: pe iPhone, „aplicație completă de sine stătătoare" (hotărârea pentru Android din noiembrie) se
poate atinge doar parțial. Puterea întreagă vine din Mac. Modul local acoperă conversația cu modelele și
uneltele personale.

## 3. Cum arată

```
iPhone (Brain iOS)                                Mac (Hermes desktop / gateway)
┌──────────────────────────┐   HTTPS + SSE      ┌──────────────────────────────┐
│ SwiftUI: Chat, Sesiuni,  │  Bearer token      │ api_server                    │
│ Conectare, Setări        │ ─────────────────► │  /api/sessions, /chat/stream  │
│        │                 │  (Tailscale sau    │  /v1/runs/{id}/approval, stop │
│ HermesKit (logică pură)  │   Wi-Fi local)     │ agent, unelte, memorie, cron  │
└────────┬─────────────────┘                    └──────────────────────────────┘
         │ faza 3: direct
         ▼
  Provideri AI (OpenRouter, Anthropic, OpenAI, DeepSeek, Kimi, Qwen, custom)
```

### Moduri (aceleași reguli ca pe Android)

| Mod | Cine rulează agentul | Când |
|---|---|---|
| **Conectat la Mac** | gateway-ul de pe Mac | faza 1; implicit cât timp nu există mod local |
| **Local** | aplicația iPhone, direct la provider | faza 3; oricând, fără Mac |

Regulile din `mobile-desktop-pairing-plan.md` rămân valabile:
- nimic nu se conectează fără să întrebe;
- fiecare conversație are modul ei, afișat discret;
- dacă Mac-ul dispare, aplicația o spune clar și nu schimbă modul pe tăcute;
- nu există sincronizare bidirecțională de baze de date.

## 4. Conectarea la Mac (faza 1)

- **Asociere:** același format de cod ca pe Android (`DesktopPairingCode`): JSON
  `{"url","key","name"}`, link `hermes-pair://host:port?key=…&name=…&tls=1` sau doar adresa. Se scanează
  QR-ul cu camera (VisionKit), se lipește sau se scrie.
- **Adresa:** recomandat HTTPS prin Tailscale (aplicația Tailscale pe iPhone + Tailscale Serve pe Mac).
  Pentru HTTP pe Wi-Fi-ul de acasă, iOS cere excepția `NSAllowsLocalNetworking` și permisiunea
  „Rețea locală"; aplicația afișează un avertisment că legătura nu e criptată.
- **Cheia** se ține în Keychain, doar pe acest dispozitiv, niciodată în setări obișnuite.
- **API folosit:** exact ce folosește deja `RemoteGatewayClient` din Android:
  - `GET/POST /api/sessions`, `GET /api/sessions/{id}`, `GET /api/sessions/{id}/messages`;
  - `POST /api/sessions/{id}/chat/stream` (SSE);
  - `POST /v1/runs/{id}/approval`, `POST /v1/runs/{id}/stop`.

  Evenimentele SSE sunt aceleași: `run.started`, `assistant.delta`, `assistant.commentary`,
  `tool.started/completed/failed`, `approval.request`, `assistant.completed`,
  `run.completed/failed/cancelled`, `error`, `done`.
- **Fundal:** la câteva secunde după ce ecranul se blochează, iOS suspendă aplicația și fluxul se rupe.
  Ce face gateway-ul azi (verificat în `gateway/platforms/api_server.py` din acest repo; de confirmat și în
  repo-ul desktop, care are nucleul mai nou):
  - `POST /api/sessions/{id}/chat/stream` **întrerupe agentul** când clientul dispare („Session SSE client
    disconnected; interrupted live run"). E intenționat: închiderea unei pagini oprește lucrul.
  - `POST /v1/runs` lasă rularea să continue, dar evenimentele au un singur abonat și nu pot fi reluate după
    deconectare. Rămâne doar starea, prin `GET /v1/runs/{id}`.

  Deci, fără schimbări, o întrebare lungă se oprește dacă blochezi telefonul. Soluția are două părți:
  - **În aplicație:** cere de la iOS timp suplimentar la ieșirea în fundal (`beginBackgroundTask`, de
    obicei ~30 s), suficient pentru răspunsurile scurte.
  - **În backend:** vezi schimbarea B de mai jos.

  Notificarea „gata" cu ecranul blocat cere push prin Apple (APNs), deci cont plătit: vine în faza 4.

### Două schimbări necesare pe Mac (utile și pentru Android)

**A. Suprafața clientului ține de sesiune.** Agentul află ce poate desena clientul din indiciul de platformă. Acum, indiciul pentru aplicația mobilă
(`ANDROID_APP_HINT`) e ales după o variabilă de mediu a procesului (`HERMES_ANDROID_BOOTSTRAP`). Asta merge doar
când runtime-ul rulează pe telefon.

Conectat la Mac, agentul nu știe că iPhone-ul (sau Android-ul în modul Desktop) desenează blocuri ```ui,
grafice și imagini. Conform regulii din `AGENTS.md` („capacitatea ține de sesiune, nu de mediul
procesului"), sesiunea creată de telefon trebuie să-și declare suprafața (de exemplu `mobile_app`), iar
gateway-ul să aleagă indiciul după sesiune.

**B. O rulare pornită de telefon supraviețuiește deconectării.**
- **Opt-in:** un câmp în cererea de chat (de exemplu `"keep_running": true`), trimis doar de clienții mobili.
  Comportamentul implicit (oprire la închiderea paginii) rămâne neschimbat.
- **La revenire,** telefonul află starea din `GET /v1/runs/{id}` și reîncarcă mesajele sesiunii.
- **Ulterior,** evenimentele pot fi păstrate scurt timp, ca fluxul să se reia din locul unde s-a rupt
  (`Last-Event-ID`).

Ambele sunt modificări mici, făcute o singură dată pentru ambele telefoane. Țin de backend, deci de repo-ul
desktop (`Catalin-1993/hermes-agent`), și se aprobă separat. Până atunci, iPhone-ul funcționează, dar cu
limitele de mai sus.

## 5. Structura codului

```
ios/
  project.yml                  XcodeGen: generează proiectul Xcode (.xcodeproj nu se comite)
  Brain/                       aplicația (SwiftUI, subțire)
    App/                       intrarea, navigarea, tema
    Features/Connect/          asociere, test de conexiune, stare în antet
    Features/Sessions/         listă, căutare, sesiune nouă
    Features/Chat/             flux, linia de lucru + foaia cu pași, aprobări, stop
    Features/Settings/
    Rich/                      desenarea blocurilor (ui, chart, imagini, tabele, widget)
    Resources/                 iconițe, Localizable.xcstrings (en, de, ro)
  Packages/HermesKit/          pachet Swift fără interfață: se testează și pe Linux
    Sources/HermesKit/
      Pairing/                 port 1:1 din DesktopPairingCode
      Gateway/                 sesiuni, mesaje, flux, aprobări, stop
      SSE/                     parserul de cadre, funcție pură
      Rich/                    port din parseRichSegments, UiSpec, ChartSpec
      Providers/               faza 3: OpenAI-compatibil, Anthropic
    Tests/HermesKitTests/
.github/workflows/ios.yml      teste HermesKit (Linux) + build pentru simulator (macOS)
```

Principii:
- **Logica nu atinge interfața.** Rețeaua e în spatele unui protocol: parserele (SSE, cod de asociere,
  blocuri vizuale) sunt funcții pure, testate cu date fixe, fără server. Pe Linux, Foundation nu are toate API-urile
  de rețea pentru fluxuri, deci tocmai separarea asta face testele posibile acolo.
- **Port fidel, nu reinventare.** Codul Kotlin e referința. Fiecare parser portat trece aceleași cazuri ca
  testele Android (`RichVisualsTest`, `RichBlocksTest`).
- **Un singur fișier de proiect, text.** XcodeGen evită conflictele din `.pbxproj` și se poate edita din cloud.

## 6. Tehnologii

| Nevoie | Alegere | De ce |
|---|---|---|
| Limbaj, UI | Swift 6, SwiftUI, `@Observable` | standardul Apple, fără dependențe |
| Concurență | async/await, `AsyncThrowingStream` pentru evenimente, `actor` pentru client | flux sigur, anulabil (Stop) |
| Rețea | `URLSession` (cereri + flux SSE) | inclus în iOS |
| Grafice ```chart | Swift Charts; radar, pâlnie, indicator desenate cu `Canvas` | nativ, arată ca restul iOS |
| Blocuri ```ui, imagini, tabele | componente SwiftUI, `AsyncImage`, `Grid` | același contract JSON ca pe Android |
| ```widget, ```html, ```mermaid, ```svg | `WKWebView` cu aceleași reguli: CSP, listă de CDN-uri permise, punte doar după atingere (port din `WidgetIntentGate`) | aceeași siguranță ca pe Android |
| Text formatat | `AttributedString` din Markdown | inclus |
| Secrete | Keychain | standard pentru chei |
| Date locale | SwiftData (faza 3); SQLite dacă apar probleme | fără dependențe la început |
| QR | VisionKit `DataScannerViewController` | inclus |
| Voce (ulterior) | Speech + `AVSpeechSynthesizer`, pe dispozitiv | privat, fără server |
| Calendar, Mementouri | EventKit | cu permisiunea ta |
| Siri, Scurtături | App Intents („Întreabă Brain") | alternativa iOS la automatizările Android |

**Dependențe externe: zero în fazele 0–2.** Dacă apare una, se fixează la versiune exactă, conform regulii
repo-ului despre fixarea dependențelor.

**Versiunea minimă propusă: iOS 18.**
- Acoperă majoritatea iPhone-urilor în uz și aduce `@Observable`, SwiftData și Swift Charts complet.
- Funcțiile noi (de ex. modelul Apple de pe dispozitiv, din iOS 26 pe iPhone-uri cu Apple Intelligence)
  se activează doar acolo unde există.

## 7. Paritate cu Android

| Funcție Android | iOS | Faza |
|---|---|---|
| Chat în flux, Stop | da | 1 |
| Linia de lucru lângă cele 3 puncte + foaia „Pași" | da | 1 |
| Aprobări (carduri) | da, prin `/approval` | 1 |
| Sesiuni (listă, reluare) | da, de pe Mac | 1 |
| Asociere prin QR / adresă | da, același format | 1 |
| Blocuri ```ui, grafice, imagini, tabele | da, nativ | 2 |
| Widget-uri, Mermaid, SVG | da, în `WKWebView` | 2 |
| Listă de provideri, chei, modele | da | 3 |
| Library, Calendar, memorie | da, local (EventKit, stocare proprie) | 3 |
| Partajare către agent | extensie de partajare | 3 |
| Voce (dictare, citire) | da, pe dispozitiv | 3–4 |
| Modele locale (llama.cpp, LiteRT) | modelul Apple de pe dispozitiv sau MLX, de evaluat | 4 |
| Rutine, Goals | pe Mac, rezultatul pe iPhone | 4 |
| Terminal, sandbox Linux, control UI, Tasker | nu (doar prin Mac) | — |

## 8. Siguranță

- Cheile (gateway, provideri) stau doar în Keychain, legate de dispozitiv.
- Cheia de gateway poate fi revocată de pe Mac.
- Nicio expunere a Mac-ului direct pe internet; recomandarea scrisă în aplicație e Tailscale.
- Aprobările se dau explicit pe telefon; aplicația nu aprobă nimic singură.
- Pagina widget-urilor are aceleași restricții ca pe Android:
  - fără rețea, în afara CDN-urilor permise;
  - puntea spre chat merge doar după o atingere, cu limită de viteză și de lungime (500 de caractere).
- Imaginile se încarcă doar prin HTTPS și niciodată în modul offline.
- Fără telemetrie.
- Manifestul de confidențialitate (`PrivacyInfo.xcprivacy`) e cerut de App Store; se adaugă de la început.

## 9. Build, teste, distribuire

| Pas | Unde | Cont Apple? |
|---|---|---|
| Teste HermesKit (`swift test`) | GitHub Actions Linux (ieftin), ori macOS | nu |
| Build pentru simulator, fără semnare | GitHub Actions macOS (Xcode fixat explicit în workflow) | nu |
| Rulare în simulator, reglaje vizuale | Mac-ul tău, cu Xcode | nu |
| Instalare pe iPhone prin cablu | Mac-ul tău; semnare gratuită, expiră în 7 zile | Apple ID gratuit |
| TestFlight (instalare fără cablu, actualizări) | GitHub Actions macOS + semnare din secrete | Apple Developer (~99 €/an) |
| App Store | după modul local (vezi riscuri) | Apple Developer |

Repo-ul e privat, deci minutele macOS în GitHub Actions se consumă de ~10 ori mai repede. Build-ul pentru
simulator rulează doar când se schimbă `ios/`, iar testele de logică rulează pe Linux.

## 10. Faze

| Faza | Conținut | Gata când | Nevoie de Mac? |
|---|---|---|---|
| **0 — fundația** | documentul aprobat; scheletul `ios/`; HermesKit cu asociere, client gateway, parser SSE, modele; teste; workflow CI | CI verde; aplicația goală compilează pentru simulator | nu |
| **1 — conectat la Mac** | ecranele Conectare, Sesiuni, Chat (flux, linia de lucru, pași, aprobări, Stop, revenire după fundal), Setări de bază; en/de/ro; schimbările A și B în backend | pe iPhone-ul tău continui o conversație începută pe Mac, iar un răspuns lung nu se pierde dacă blochezi ecranul | da, pentru rulare |
| **2 — afișare vizuală** | text formatat, imagini, tabele, ```ui, ```chart, widget/mermaid/svg; cazuri de test comune cu Android | același răspuns arată la fel pe ambele telefoane | pentru reglaje |
| **3 — mod local** | provideri și chei, conversații locale, unelte iOS (Calendar, Mementouri, Library, memorie, web), App Intents, partajare | aplicația e utilă cu Mac-ul închis | pentru rulare |
| **4 — distribuire și extra** | cont Apple Developer, semnare în CI, TestFlight, push la final de rulare, widget-uri iOS, voce, model pe dispozitiv | actualizări prin TestFlight, fără cablu | o dată, pentru configurare |

Fiecare fază se livrează separat, pe ramura `claude/ios-app` sau pe ramuri derivate, cu teste și cu un ghid
scurt de verificare pe telefon.

## 11. Riscuri

- **App Store:** o aplicație care funcționează doar cu un server propriu poate fi respinsă la revizuire.
  Modul local (faza 3) trebuie să existe înainte de App Store; TestFlight pentru uz personal nu are problema asta.
- **Fără Mac acum:** interfața nu se poate vedea până nu rulează pe Mac. De aceea faza 0 se oprește la logică
  și la build. Ecranele se scriu, dar se reglează vizual doar cu simulatorul.
- **Ecran blocat în timpul unui răspuns:** azi gateway-ul oprește agentul când fluxul se rupe. Fără schimbarea B,
  răspunsurile lungi se pierd pe iPhone. Schimbarea e opt-in, deci nu afectează desktopul.
- **Divergența backend-ului:** Android are un nucleu mai vechi; Mac-ul are nucleul nou. iOS vorbește cu
  Mac-ul, deci urmează API-ul de acolo. Schimbările de API se acoperă cu teste de contract.
- **Două implementări ale acelorași blocuri** (Kotlin și Swift) pot diverge. Remediu: cazuri de test comune
  (JSON intrare → rezultat așteptat) pe care le trec ambele.
- **Domeniul repo-ului:** `AGENTS.md` descrie acum doar aplicația Android. Când intră primul cod iOS,
  domeniul se extinde explicit (secțiune nouă + `ios/AGENTS.md`), cu acordul tău.

## 12. Hotărâri de luat

1. **Ordinea modurilor:** conectat la Mac întâi, local în faza 3 (recomandat). Alternativa e local de la
   început, cu valoare mai târzie.
2. **Versiunea minimă iOS:** 18 (recomandat) sau mai nouă.
3. **Numele și identificatorul:** „Brain" și `com.mobilefork.hermesagent`, ca pe Android? Identificatorul
   se poate schimba ușor doar până la primul TestFlight.
4. **Cele două schimbări în backend-ul de pe Mac** (secțiunea 4: suprafața pe sesiune și rularea care
   supraviețuiește deconectării): de acord să le facem în `Catalin-1993/hermes-agent`?
5. **Contul Apple Developer:** când (necesar abia în faza 4).

Până la răspuns, faza 0 nu depinde de aceste hotărâri, în afară de 1 și 3, care schimbă doar nume și
ordine, nu fundația.
