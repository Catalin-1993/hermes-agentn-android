# Arhitectura aplicației iOS (Brain pentru iPhone)

Stare la 30 dec 2026: **faza 1 e scrisă**, de verificat pe un iPhone real cu un model real. Aplicația din `ios/` are
conversații, modele, aprobări, Librărie, Calendar, Mementouri și căutare web (secțiunea 5). Analiza a pornit de la `codex/termux-five-goals` (commit `c2810049`), de la planul
`mobile-desktop-pairing-plan.md` și de la API-ul din `gateway/platforms/api_server.py`.

## 1. Pe scurt

- **Agentul stă în telefon.** Aplicația include nucleul Hermes (Python), ca pe Android: bucla de raționament,
  memoria, skills, pașii, căutarea în conversații. Merge fără Mac și fără server; e nevoie doar de internet
  pentru modelul AI.
- **Interfața e nativă SwiftUI**, cu același limbaj vizual și aceleași blocuri vizuale ca pe Android.
- **Mac-ul e opțional.** Conectat la el, telefonul poate folosi și agentul complet, cu terminal.
- Telefonul vorbește cu agentul prin **același API** în ambele cazuri: pe el însuși (`127.0.0.1`) sau pe Mac.
  Interfața se scrie o singură dată.
- Limita principală: iOS nu permite procese separate, deci **nu există terminal pe iPhone**.

## 2. Ce limitează iOS, față de Android

| Pe Android | Pe iPhone | Ce facem |
|---|---|---|
| Runtime Python în aplicație (Chaquopy) | Se poate, cu Python 3.13 pentru iOS | **Același nucleu, inclus în aplicație** |
| Terminal, sandbox Linux (proot), pachete | Interzise: fără procese separate, fără cod descărcat (regula App Store 2.5.2) | Doar prin Mac |
| Unelte de fișiere (prin shell) | Shell-ul lipsește | Un mic modul de fișiere în Python pur, limitat la dosarele aplicației |
| Browser automatizat, MCP prin `stdio` | Au nevoie de procese | Căutare și citire web prin HTTPS; MCP prin HTTP, de evaluat |
| Control UI prin accesibilitate, Tasker | Interzise | Scurtături iOS (App Intents, Siri) ca alternativă |
| Serviciu în fundal care ține conversația vie | Aplicația e suspendată la câteva secunde după ce iese din ecran | Timp suplimentar de la iOS; reluarea turei la revenire (secțiunea 5) |
| Rutine programate pe telefon | Fundalul nu e garantat | Rulează când deschizi aplicația sau pe Mac |
| Instalare liberă a APK-ului | Doar semnat de Apple | Cablu + Xcode (gratuit, expiră în 7 zile) sau TestFlight (cont plătit) |

## 3. Ce am verificat

Testele din `ios/BrainTests/` rulează în aplicația reală, în simulator, prin workflow-ul `iOS`. Folosesc
nucleul **nemodificat** și același client ca ecranul de chat. Modelul e simulat, deci nu e nevoie de cont
sau de cheie.

Rezultat din 30 decembrie, simulator iPhone 17 Pro, Python 3.13.4:

| Verificare | Rezultat |
|---|---|
| Aplicația pornește agentul inclus în ea | da |
| O tură cu mai multe unelte, cu răspuns în flux | da |
| Memoria trece într-o conversație nouă | da |
| Skill creat și văzut în conversația nouă | da |
| Lista de pași; căutarea în conversații vechi | da |
| Serverul de chat refuză o cheie greșită | da |
| Compilare pentru iPhone real (arm64), fără semnare | da |
| HTTPS spre un provider real (OpenRouter, lista de modele) | da |
| Procese separate (terminal) | nu: `ios does not support processes` |
| Fișiere, Calendar și Mementouri, cu aprobare | da |
| O zi dintr-un eveniment care se repetă se schimbă singură | da |
| Stop în timpul unei aprobări, apoi conversația continuă | da |
| Căutare și citire web reale, fără cheie | da |
| Memorie folosită, la vârf | 266 MB |

Ultimele trei rânduri și timpul de mai jos vin dintr-o rulare din 29 decembrie a nucleului într-o aplicație de test, înainte
ca aplicația Brain să existe.

Încărcarea nucleului durează 6,8 s pe un Mac Intel foarte lent (20 s înainte de precompilare). Timpul real se
află abia pe un iPhone.

**Cât ocupă** aplicația compilată pentru iPhone, fără semnare:

| Parte | Instalat |
|---|---|
| Python 3.13 și modulele native | 38 MB |
| Biblioteci Python | 43 MB |
| Nucleul Hermes, fără ce nu e pentru telefon | 41 MB |
| **Total** | **124 MB**, adică ~44 MB comprimat |

E peste estimarea inițială (~80 MB instalat, ~24 MB descărcare), pentru că include fișierele precompilate, care
scurtează pornirea, și biblioteca Anthropic, necesară pentru modelele Claude cu cheie proprie. Dacă mai trebuie redusă, `ios/python/core-excludes.txt` e locul.

**Ce nu e verificat încă:** rularea pe un iPhone fizic, consumul de baterie, un model real cu cheie, acceptarea
în App Store.

## 4. Cum arată

```
iPhone (Brain)
┌────────────────────────────────────────────────┐
│ SwiftUI: Chat, Sesiuni, Modele, Setări          │
│        │                                        │
│ HermesKit: client API, flux, blocuri vizuale    │
│        │ HTTP + SSE, cheie, doar 127.0.0.1      │        opțional, faza 3
│        ├───────────────────────────────┐        │   HTTPS (Tailscale)
│        ▼                               └────────┼──────────────► Mac: Hermes desktop
│ Python 3.13 + nucleul Hermes                    │                (același API, plus terminal)
│   buclă, memorie, skills, pași, căutare         │
│        │ punte                                  │
│ Unelte iOS: Calendar, Mementouri, Library,      │
│   fișiere, web                                  │
└────────┬───────────────────────────────────────┘
         ▼ HTTPS
  Provideri AI (OpenRouter, Anthropic, OpenAI, DeepSeek, Kimi, Qwen, custom)
```

| Mod | Cine rulează agentul | Când |
|---|---|---|
| **Pe telefon** (implicit) | nucleul din aplicație | faza 1; oricând, fără Mac |
| **Conectat la Mac** | gateway-ul de pe Mac | faza 3; pentru terminal și proiecte |

Regulile din `mobile-desktop-pairing-plan.md` rămân valabile:
- telefonul e de sine stătător și nu se conectează nicăieri fără să întrebe;
- fiecare conversație are modul ei, afișat discret;
- dacă Mac-ul dispare, aplicația o spune clar și nu schimbă modul pe tăcute;
- nu există sincronizare bidirecțională de baze de date.

## 5. Agentul din telefon

- **Pornire:** Python pornește o singură dată, pe un fir separat, după ce apare interfața. Fișierele sunt
  precompilate, pentru că o aplicație instalată nu își poate scrie singură cache-ul.
- **Legătura:** serverul de chat ascultă doar pe `127.0.0.1`, cu o cheie aleatoare la fiecare pornire.
- **Calendar și Mementouri** sunt cele ale telefonului, prin EventKit. Agentul ajunge la ele printr-o punte din Python în
  Swift (`AppDoor`). Fiecare modificare cere aprobarea ta, iar cardul spune despre ce eveniment e vorba.
- **Librăria e un dosar de fișiere**, nu o bază de date ca pe Android: paginile sunt Markdown, se văd în aplicație și în
  „Fișiere" › Brain. Uneltele de fișiere (`library.py`, Python pur) nu pot ieși din el.
- **Web:** căutarea și citirea merg fără cheie, prin serviciile gratuite din nucleu (Exa, Parallel, Firecrawl, Keenable).
  Ce caută agentul ajunge deci la ele.
- **Suprafața:** agentul află din configurare că scrie pentru iPhone și ce poate desena aplicația. Fără schimbarea A,
  necesară doar când e conectat la Mac.
- **Fundal:** după câteva secunde cu ecranul blocat, iOS suspendă aplicația.
  - Aplicația cere timp suplimentar (`beginBackgroundTask`, de obicei ~30 s), destul pentru răspunsuri scurte.
  - Dacă tot se întrerupe, conversația e deja salvată, iar la revenire apare „Încearcă din nou".
  - Pe iOS 26 sau mai nou se evaluează `BGContinuedProcessingTask`, pentru ture lungi pornite de tine.

## 6. Conectarea la Mac (faza 3, opțional)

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

**A. Suprafața clientului ține de sesiune.** Agentul află ce poate desena clientul din indiciul de platformă.
Acum, indiciul pentru aplicația mobilă (`ANDROID_APP_HINT`) e ales după o variabilă de mediu a procesului
(`HERMES_ANDROID_BOOTSTRAP`). Asta merge doar când runtime-ul rulează pe telefonul Android.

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
desktop (`Catalin-1993/hermes-agent`), și se aprobă separat. Modul de pe telefon nu depinde de ele: acolo nucleul vine
cu aplicația.

## 7. Structura codului

Există acum:

```
ios/
  Brain.xcodeproj              proiectul Xcode; fișierele noi intră singure
  Brain/                       aplicația (SwiftUI, subțire)
    Agent/                     pornește Python și agentul; răspunde când Python cere ceva aplicației
    Phone/                     Calendar și Mementouri (EventKit)
    Chat/, Conversations/, Models/, Library/, Settings/, Approvals/, Status/   câte un folder pentru fiecare ecran
    Localizable.xcstrings      textele: en, de, ro
  BrainTests/                  teste în aplicație, cu agentul real și un model simulat
  Packages/HermesKit/          pachet Swift fără interfață: se testează și pe Linux
    Gateway/                   sesiuni, mesaje, flux, aprobări, stop
    SSE/                       parserul de cadre
    Chat/, Approvals/, Models/, Phone/   turele și pașii, Markdown, cereri de aprobare, provideri, date și ore
  python/brain_ios/            pornirea agentului, alegerea modelului, uneltele de iPhone
  python/core-excludes.txt     ce nu intră în telefon din nucleu
  scripts/                     construirea nucleului, împachetarea în aplicație, testul în simulator
.github/workflows/ios.yml      teste HermesKit (Linux) + aplicația în simulator și build de iPhone (macOS)
```

Se adaugă pe parcurs: ecranul de conectare la Mac, `Brain/Rich/` și `HermesKit/Rich/` (blocurile vizuale), `HermesKit/Pairing/`.

Principii:
- **Nucleul rămâne unul singur.** iOS folosește aceleași fișiere Python ca Android. Diferențele stau în
  `python/brain_ios/` și într-o listă de părți excluse, nu într-o copie modificată.
- **Logica nu atinge interfața.** Rețeaua e în spatele unui protocol: parserele (SSE, cod de asociere,
  blocuri vizuale) sunt funcții pure, testate cu date fixe, fără server. Pe Linux, Foundation nu are toate API-urile
  de rețea pentru fluxuri, deci tocmai separarea asta face testele posibile acolo.
- **Port fidel, nu reinventare.** Codul Kotlin e referința. Fiecare parser portat trece aceleași cazuri ca
  testele Android (`RichVisualsTest`, `RichBlocksTest`).
- **Proiectul Xcode se deschide direct,** fără unelte în plus. Folderele sunt sincronizate cu discul, deci
  `project.pbxproj` rămâne mic și se schimbă rar.

## 8. Tehnologii

| Nevoie | Alegere | De ce |
|---|---|---|
| Agent | Python 3.13 pentru iOS (BeeWare Python-Apple-support) + nucleul Hermes | aceeași versiune ca pe Android; verificat în simulator |
| Biblioteci native | `pydantic-core` și `jiter`, compilate de noi din Rust; restul au variantă iOS sau Python pur | nu au build public pentru iOS |
| Limbaj, UI | Swift 6, SwiftUI, `@Observable` | standardul Apple, fără dependențe |
| Concurență | async/await, `AsyncThrowingStream` pentru evenimente, `actor` pentru client | flux sigur, anulabil (Stop) |
| Rețea | `URLSession` (cereri + flux SSE) | inclus în iOS |
| Grafice ```chart | Swift Charts; radar, pâlnie, indicator desenate cu `Canvas` | nativ, arată ca restul iOS |
| Blocuri ```ui, imagini, tabele | componente SwiftUI, `AsyncImage`, `Grid` | același contract JSON ca pe Android |
| ```widget, ```html, ```mermaid, ```svg | `WKWebView` cu aceleași reguli: CSP, listă de CDN-uri permise, punte doar după atingere (port din `WidgetIntentGate`) | aceeași siguranță ca pe Android |
| Text formatat | `AttributedString` din Markdown | inclus |
| Secrete | Keychain | standard pentru chei |
| Date locale | baza SQLite a nucleului (sesiuni, memorie) | o singură sursă; aplicația nu ține o copie |
| QR | VisionKit `DataScannerViewController` | inclus |
| Voce (ulterior) | Speech + `AVSpeechSynthesizer`, pe dispozitiv | privat, fără server |
| Calendar, Mementouri | EventKit | cu permisiunea ta |
| Siri, Scurtături | App Intents („Întreabă Brain") | alternativa iOS la automatizările Android |

**Dependențe Swift externe: zero.** Python și bibliotecile lui sunt fixate la versiune exactă și sumă de
control, conform regulii repo-ului.

**Versiunea minimă propusă: iOS 18.**
- Aduce `@Observable` și Swift Charts complet. Python-ul inclus merge de la iOS 13.
- Funcțiile noi (de ex. modelul Apple de pe dispozitiv, din iOS 26 pe iPhone-uri cu Apple Intelligence)
  se activează doar acolo unde există.

## 9. Paritate cu Android

| Funcție Android | iOS | Faza |
|---|---|---|
| Agentul Hermes: buclă, memorie, skills, pași, căutare | da, același nucleu | 1 |
| Chat în flux, Stop, linia de lucru + foaia „Pași" | da | 1 |
| Aprobări (carduri) | da | 1 |
| Listă de provideri, chei, modele | da | 1 |
| Library, Calendar | da, plus Mementouri (EventKit) | 1 |
| Fișiere | da, în dosarele aplicației | 1 |
| Căutare și citire web | da, prin HTTPS | 1 |
| Sub-agenți, Goals | nucleul le are; de verificat pe iOS | 2 |
| Blocuri ```ui, grafice, imagini, tabele | da, nativ | 2 |
| Widget-uri, Mermaid, SVG | da, în `WKWebView` | 2 |
| Asociere cu Mac-ul prin QR / adresă | da, același format | 3 |
| Partajare către agent, Siri, Scurtături | extensie de partajare, App Intents | 3 |
| Voce (dictare, citire) | da, pe dispozitiv | 3–4 |
| Modele locale (llama.cpp, LiteRT) | modelul Apple de pe dispozitiv sau MLX, de evaluat | 4 |
| Rutine | la deschiderea aplicației sau pe Mac | 4 |
| Terminal, sandbox Linux, control UI, Tasker | nu (terminal doar prin Mac) | — |

## 10. Siguranță

- Cheile (provideri, Mac) stau în Keychain, legate de dispozitiv. Agentul le primește la pornire, în memorie.
- Serverul agentului ascultă doar pe `127.0.0.1` și refuză orice cerere fără cheia sesiunii (verificat în simulator).
- Skills instalate sunt instrucțiuni text. Pe iPhone, aplicația nu descarcă și nu rulează cod nou.
- Cheia de gateway poate fi revocată de pe Mac.
- Nicio expunere a Mac-ului direct pe internet; recomandarea scrisă în aplicație e Tailscale.
- Aprobările se dau explicit pe telefon; aplicația nu aprobă nimic singură.
- Pagina widget-urilor are aceleași restricții ca pe Android:
  - fără rețea, în afara CDN-urilor permise;
  - puntea spre chat merge doar după o atingere, cu limită de viteză și de lungime (500 de caractere).
- Imaginile se încarcă doar prin HTTPS și niciodată în modul offline.
- Fără telemetrie.
- Manifestul de confidențialitate (`PrivacyInfo.xcprivacy`), cerut de App Store, există și se completează cu fiecare funcție.

## 11. Build, teste, distribuire

| Pas | Unde | Cont Apple? |
|---|---|---|
| Teste HermesKit (`swift test`) | GitHub Actions Linux (ieftin), ori macOS | nu |
| Build pentru simulator, fără semnare | GitHub Actions macOS (Xcode fixat explicit în workflow) | nu |
| Rulare în simulator, reglaje vizuale | Mac-ul tău, cu Xcode | nu |
| Instalare pe iPhone prin cablu | Mac-ul tău; semnare gratuită, expiră în 7 zile | Apple ID gratuit |
| TestFlight (instalare fără cablu, actualizări) | GitHub Actions macOS + semnare din secrete | Apple Developer (~99 €/an) |
| App Store | când decizi (vezi riscuri) | Apple Developer |

Repo-ul e public, deci minutele macOS în GitHub Actions sunt gratuite. Coada poate fi însă lungă: pe
29 decembrie, joburile Apple Silicon au fost anulate de mai multe ori din lipsă de mașini. De aceea verificarea
rulează și pe Mac-uri Intel, iar testele de logică rămân pe Linux.

### Prima verificare pe iPhone

1. Pe Mac: pașii din `ios/README.md`, apoi Run cu telefonul conectat.
2. **Modele** › un furnizor › lipește cheia › „Salvează și folosește". Trimite un mesaj.
3. Spune-i ceva despre tine și acceptă cardul. Închide Mac-ul, începe un chat nou și întreabă-l ce știe.
4. Cere-i o pagină în Librărie, un eveniment și un memento. Verifică-le în Fișiere, Calendar și Mementouri.
5. Pune o întrebare lungă și blochează ecranul un minut. La revenire, răspunsul e gata sau apare „Încearcă din nou".
6. Notează cât durează pornirea și cât scade bateria într-o oră de folosire.

## 12. Faze

| Faza | Conținut | Gata când | Nevoie de Mac? |
|---|---|---|---|
| **0 — fundația (gata)** | nucleul redus și scriptul care îl construiește; proiectul Xcode; HermesKit cu client API, parser SSE, modele; teste; CI | aplicația goală pornește agentul în simulator și primește un răspuns simulat | nu |
| **1 — agentul în telefon (scrisă)** | Chat, Sesiuni, Modele, Setări; memorie, skills, pași, aprobări, Stop; fișiere, web, Calendar, Mementouri, Library; fundal și revenire; en/de/ro | porți o conversație reală pe iPhone, cu Mac-ul închis, iar agentul ține minte data viitoare | da, pentru instalare |
| **2 — afișare vizuală** | text formatat, imagini, tabele, ```ui, ```chart, widget/mermaid/svg; cazuri de test comune cu Android | același răspuns arată la fel pe ambele telefoane | pentru reglaje |
| **3 — conectat la Mac** | asociere QR, sesiuni de pe Mac, schimbările A și B în backend; App Intents, partajare | continui pe iPhone o conversație începută pe Mac | da, pentru rulare |
| **4 — distribuire și extra** | cont Apple Developer, semnare în CI, TestFlight, notificări push, widget-uri iOS, voce, model pe dispozitiv | actualizări prin TestFlight, fără cablu | o dată, pentru configurare |

Fiecare fază se livrează separat, pe ramura `claude/ios-app` sau pe ramuri derivate, cu teste și cu un ghid
scurt de verificare pe telefon.

## 13. Riscuri

- **App Store:** Python inclus în aplicație e permis cât timp codul vine odată cu ea. Riscul scade, pentru că
  aplicația e utilă și fără Mac, dar acceptarea nu se poate garanta dinainte.
- **Biblioteci compilate de noi:** `pydantic-core` și `jiter` trebuie recompilate la fiecare actualizare. O fac
  `build-core.sh` și CI-ul.
- **Memorie și pornire:** Python adaugă memorie și un timp de pornire (cifrele, în secțiunea 3). Se măsoară pe un
  iPhone real la începutul fazei 1, înainte de restul ecranelor.
- **Fără Mac acum:** interfața nu se poate vedea până nu rulează pe Mac. De aceea faza 0 se oprește la logică
  și la build. Ecranele se scriu, dar se reglează vizual doar cu simulatorul.
- **Ecran blocat în timpul unui răspuns:** pe telefon, o tură lungă se poate întrerupe și se reia la revenire.
  Conectat la Mac, gateway-ul oprește azi agentul când fluxul se rupe; schimbarea B rezolvă asta, opt-in.
- **Divergența backend-ului:** Android are un nucleu mai vechi; Mac-ul are nucleul nou. iOS folosește
  același nucleu ca Android, iar conectat la Mac urmează API-ul de acolo. Schimbările de API se acoperă cu teste de contract.
- **Două implementări ale acelorași blocuri** (Kotlin și Swift) pot diverge. Remediu: cazuri de test comune
  (JSON intrare → rezultat așteptat) pe care le trec ambele.
- **Domeniul repo-ului:** regulile pentru iPhone stau în `ios/AGENTS.md`. `AGENTS.md` din rădăcină descrie
  în continuare doar aplicația Android; se extinde cu acordul tău.
- **Revenirea din fundal:** iOS poate închide portul serverului cât timp aplicația e suspendată. Simulatorul nu
  arată asta; se verifică pe un iPhone la începutul fazei 1, iar serverul se repornește dacă e nevoie.

## 14. Hotărâri

Aprobat: agentul în telefon din faza 1, Mac-ul în faza 3.

Ales implicit în faza 0, ușor de schimbat acum:
1. **Versiunea minimă iOS:** 18.
2. **Numele și identificatorul:** „Brain" și `com.mobilefork.hermesagent`, ca pe Android. Identificatorul
   se poate schimba ușor doar până la primul TestFlight.

De luat:
1. **Cele două schimbări în backend-ul de pe Mac** (secțiunea 6: suprafața pe sesiune și rularea care
   supraviețuiește deconectării): de acord să le facem în `Catalin-1993/hermes-agent`?
2. **Contul Apple Developer:** când (necesar abia în faza 4).

Faza 1 nu depinde de ele.
