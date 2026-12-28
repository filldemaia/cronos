# Cronos 2.1 — auditoria i fases de desenvolupament

Base revisada: `af3275c5eeb0a8ce096ee98eb6f421e7ab174055`; aquesta secció recull l’auditoria inicial i les propostes històriques, no l’estat final de la branca. Consulteu l’apartat de seguiment al final per als canvis ja verificats. Preservem v2.0.1 (codi 10), Android 8+, GPL, català, identitat, tres ginys, ràdio i alarmes. La recepta F-Droid continua apuntant a la seva revisió anterior.

## Resum

L'app és una base considerable, no cal redissenyar-la sencera. La navegació de quatre seccions, el rellotge fosc, la identitat gràfica, les emissores i el reproductor són coherents en telèfon. La prioritat és que les alarmes siguin fiables i que la interfície mostri la veritat; després, millorar les pantalles grans i l'accessibilitat.

## Prioritats (més importants primer)

| Prioritat | Evidència i conseqüència | Acció i criteri d'acceptació |
|---|---|---|
| P0 | A `radio/alarm/AlarmScheduler.kt`, `armAll()` copia CE (DataStore desbloquejat) sobre DE; `handleAlarmFired()` modifica només DE quan el dispositiu és bloquejat. Pot perdre's la desactivació d'una alarma única abans del desbloqueig. També figura com a pendent a l'auditoria anterior. | Reconciliar transaccionalment per identificador i generació, conservar baixes/desactivacions i resoldre el conflicte amb l'edició posterior de l'usuari. Provar reinici, direct boot, desbloqueig, edició, eliminació i córrer dues operacions en paral·lel; mai tornar a activar una alarma consumida/esborrada. La regla de data caducada ajuda però no substitueix reconciliació. |
| P0 | `AndroidManifest.xml` exporta `PlaybackService` per al navegador multimèdia; `onStartCommand()` accepta ordres internes (incloent JSON de programació, aturar, reproduir i volum de l'alarma) sense una validació explícita d'origen. Una app externa que pugui iniciar el servei podria alterar la reproducció o injectar una ordre. És un risc de codi, no una explotació reproduïda. | Separar ordres internes de la interfície pública de MediaBrowser/MediaSession, mantenir Android Auto i controls legítims. Revisar els intents pendents i `onGetRoot`, que no filtra clients; provar una app externa de test sense permís i controls legítims. No tancar el servei a cegues. |
| P1 | `RadioViewModel.saveSchedule()` avisa quan no es pot armar, però guarda la intenció d'activar-la abans de comprovar-ho. En activar manualment, `setScheduleEnabled()` no emet avís si no hi ha data següent. | Distingir configurada, armada i no armada; mostrar causa/acció en el lloc, conservar intenció quan manca permís, no mostrar una alarma com a assegurada sense armar-la. Provar revocació i retorn del permís, fallada al sistema i dates invàlides. |
| P1 | Captura real `docs/captures/tab-s9/01_rellotge.png`: el lema se solapa amb la gràfica Donec perficiam i es retalla la part baixa. `ClockScreen.kt` calcula posicions globals i duplica vistes invisibles per reservar espai; fràgil davant geometria i font. | Fer un layout adaptatiu explícit que no se superposi, mantenint el telèfon original. Provar 320/360dp, vertical/horitzontal, tauleta i font 1,3x/2x. |
| P1 | `PlayerScreen.kt` usa `stations.chunked(3)` i una columna amb scroll; a `tab-s9/02_radio.png` hi ha tres targetes molt amples. La captura d'alarmes mostra poques targetes alhora, possiblement amb scroll. | Graella nativa adaptativa, màxim d'amplada de targeta i continguts, aprofitar espai de tauleta. Mantenir navegació coherent i reevaluar si cal rail natiu. Preservar cerca/emissores, posició de scroll i reproductor. |
| P1 | Controls amb icones petites i selector de format de graella/text sense semàntica explícita de selecció; no hi ha proves instrumentades ni TalkBack executat en aquesta revisió. | Àrees tàctils mínim 48dp (no confondre mida d'icona amb àrea tàctil), estat anunciat i etiquetes úniques, font gran, contrast, errors sense dependre del color; provar amb lector i navegació de teclat. |
| P2 | Configuració permet HTTP i HTTPS; `usesCleartextTraffic=true` cobreix tota l'app. Hi ha almenys dues emissores integrades HTTP legítimes: Ràdio Fraga i Ràdio Arrels. | Verificar equivalents HTTPS amb fonts oficials. Advertir en afegir HTTP i limitar transport insegur quan es pugui, sense suprimir emissores legítimes abans de comprovar-ho. Revisar URLs i redireccions. |
| P2 | `CronosRoot.kt` canvia contingut de pestanya per branca; scroll pot perdre's en reentrar. `FullPlayerScreen.kt` té animació infinita a l'indicador directe. | Conservar estat de navegació i scroll quan tingui sentit; controlar feedback de càrrega, buffer i error i permetre reducció de moviment. Provar rotació, sortida/retorn, pantalla bloquejada i canvi d'emissora. |
| P3 | `PlaybackService.kt` concentra moltes responsabilitats (motor, memòria intermèdia, notificacions, alarmes, estat). | Fer perfils amb dispositiu real abans de dividir o tornar a dissenyar: CPU, memòria, ràdio contínua i latència en canvi d'emissora. Extreure només blocs amb proves i valor demostrable. |

### P0: contracte de reconciliació proposat (no implementat encara)

Conservar una revisió monotònica per alarma amb marca de consum o esborrat. Les operacions CE/DE han de ser idempotents. Una marca DE de consum de la mateixa generació preval sobre la còpia CE antiga; una edició explícita nova preval sobre la marca de la generació anterior. Una eliminació no s'ha de recrear des d'una còpia vella. Escriure la versió reconciliada a ambdós espais i només després rearmar; no esborrar tombstones fins a confirmar la sincronització. Evitar que una fallada de lectura es confongui amb una llista buida. Si el dispositiu roman bloquejat, emprar la còpia DE sense requerir CE; provar migració des de dades 2.0.1 i interrupció entre les dues escriptures. Tant la implementació com les proves han de considerar l'API del sistema i revisió de generació de l'intent que es dispara.

Casos obligatoris: one-shot a DE abans de desbloquejar; alarmes recurrents que es rearmen; alarma esborrada amb còpia vella; edició nova després del consum; fallada d'una escriptura de mirall; recepció d'un intent antic; absència de permís exacte i tornada del permís; canvi de zona/hora i reinici. No equivalen a proves superades fins a executar-les.

## Fases de disseny

0. **Base i fiabilitat:** mantenir la versió estable, preparar proves i resoldre P0. El primer èxit és que una alarma continuï complint realment la seva funció.
1. **Jerarquia i composició:** adaptar el rellotge i la graella a orientacions, eliminar col·lisions i amplades excessives. No substituir l'aparença catalana ni disfressar Android d'iOS.
2. **Interacció i accessibilitat:** controls consistents Material3, àrees tàctils de 48dp, contrast, TalkBack, escala de text, selecció clara i desfer quan correspongui. El botó Enrere i els permisos continuen sent natius.
3. **Moviment i resposta:** animacions amb propòsit (feedback), interrupció natural, menys moviment si es prefereix; estats de reproducció/alarma explícits.
4. **Validació:** captures comparables de totes les pantalles, telèfon/tauleta, temes, orientació, tipografia i prova real d'alarmes/ràdio/ginys. Només plantejar versió 2.1 després d'això.

Fonts: [Apple: design principles](https://developer.apple.com/design/human-interface-guidelines/design-principles), [typography](https://developer.apple.com/design/human-interface-guidelines/typography), [motion](https://developer.apple.com/design/human-interface-guidelines/motion), [accessibility](https://developer.apple.com/design/human-interface-guidelines/accessibility), [Android: accessibility Compose](https://developer.android.com/develop/ui/compose/accessibility/api-defaults), [Android 14: exact alarms](https://developer.android.com/about/versions/14/changes/schedule-exact-alarms). La skill [apple-design](https://github.com/emilkowalski/skills/tree/main/skills/apple-design) és inspiració per a la revisió, no una dependència.

## Eines i abast

- **Ponytail:** principi aplicat de canvi mínim (sense reescriure UI o components crítics sense validació). La skill externa no s'ha executat ni instal·lat al projecte; no es presenta com a tal.
- **Graphify:** versió local 0.9.137, anàlisi del codi sense motor IA remot. Graf inicial: 1.292 nodes, 3.320 relacions i 68 comunitats. Serveix per navegar per les dependències; manifest i XML s'han revisat manualment perquè no tots els fitxers són analitzables.
- **Agent Skills:** dues skills portables locals a `.agents/skills/` i regles `AGENTS.md`; no cal cap instal·lació de pagament.
- **OmniRoute:** no s'ha trobat una connexió autoritzada i disponible de cost zero; no s'han creat comptes ni enviat codi a models externs. No està activat ni necessari per editar localment.

## Verificació d'aquesta iteració

- Revisió del codi, dependències i captures originals Pixel 8 i Tab S9 del repositori.
- 74 anotacions `@Test` localitzades al codi actual; això no equival a executar-les. La documentació anterior recull 68 proves unitàries superades i una comprovació real anterior de la variant R8.
- `./gradlew` no era executable: permís reparat. S'ha incorporat el SHA-256 oficial de la distribució Gradle 9.5.0 per verificar la descàrrega futura.
- S'ha intentat `./gradlew --no-daemon testDebugUnitTest lintDebug assembleDebug`; la JVM no pot descarregar Gradle en aquest entorn (xarxa inaccessible/rebuig del proxy) i no hi ha Android SDK ni emulador. No hem declarat superada cap prova d'aquesta execució.
- Validació estàtica superada: sintaxi Bash del wrapper, 30 XML i 1 JSON vàlids, `git diff --check` net; el graf local final s’ha regenerat (1.302 nodes, 3.335 relacions, 72 comunitats). No són proves funcionals.
- No s'ha modificat l'app Kotlin/Compose, les alarmes ni la publicació en aquesta iteració. Els canvis crítics requereixen el contracte i les proves anteriors.

### CI per a la branca de desenvolupament

`.github/workflows/cronos-ci.yml` executa les proves unitàries, lint i compilació debug amb el wrapper Gradle 9.5.0, Temurin JDK 21, API 36 i Build Tools 36.0.0. Només s'executa automàticament amb pushes a `2.1-dev` d'un repositori públic, en runner estàndard `ubuntu-24.04` (gratuït per a repositoris públics). La condició del job impedeix executar-lo per tags, altres branques o repositoris privats, també en l'execució manual. Es pot habilitar la selecció manual quan GitHub tingui el workflow disponible segons les seves regles per a la branca predeterminada; el primer push a `2.1-dev` és el mecanisme previst. Les execucions anteriors de la mateixa branca es cancel·len i el job té límit de 30 minuts.

No utilitza secrets, claus de signatura, publicació, runners de pagament, ni permisos d'escriptura. Les dues accions oficials estan fixades a SHA complet; no es conserva el token al checkout. No puja l'APK ni altera F-Droid, que té un repositori i un commit de referència separats. Un resultat verd demostrarà verificació de compilació, tests unitaris i lint en el runner; **no** substituirà les proves reals d'alarmes, ginys, direct boot, accessibilitat i ràdio. El workflow s'ha preparat localment, encara no s'ha executat a GitHub.

Referències: [GitHub: sintaxi i runners](https://docs.github.com/en/actions/reference/workflows-and-actions/workflow-syntax), [events](https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows), [seguretat](https://docs.github.com/en/actions/reference/security/secure-use), [imatge Ubuntu 24.04](https://github.com/actions/runner-images/blob/main/images/ubuntu/Ubuntu2404-Readme.md), [AGP 9.3](https://developer.android.com/build/releases/agp-9-3-0-release-notes), [setup-java](https://github.com/actions/setup-java).

### Fase 1: proposta local d'interfície adaptativa

S'ha preparat un canvi Compose sense noves dependències: el rellotge conserva la composició anterior en telèfons amb prou espai. Per a pantalles estretes, baixes, horitzontals, tauletes i fonts ampliades, l'hora, la data i el símbol ocupen espai real en un layout amb scroll; a l'horitzontal ample l'hora i la gràfica se situen costat per costat, sense superposar-se. La graella de ràdio manté tres columnes en la major part de telèfons, en fa dues si falta amplada i fins a sis si hi ha espai, amb un màxim de 1080dp i menys columnes amb font gran. No es canvien emissores, reproducció, alarmes, navegació, colors, logotips ni versió.

S'han afegit proves unitàries de les regles adaptatives i una prova instrumentada de Compose que comprova que l'hora és única i que l'hora i el símbol es poden visualitzar amb font 2x. Cal executar-les; no s'han verificat encara perquè l'entorn no disposa d'Android SDK ni d'una descàrrega Gradle operativa. La CI verifica la compilació/unit tests/lint debug, però la prova instrumentada requereix `./gradlew connectedDebugAndroidTest` en dispositiu/emulador.

Matriu de validació real abans d'aprovar: 320 i 360dp a font normal; telèfon ample a font 1,3x i 2x; telèfon horitzontal curt; Tab S9 vertical i horitzontal (incloent font 2x); rellotge amb la frase més llarga i mida d'hora màxima; graella amb darrera fila incompleta i emissions actives; TalkBack, scroll i rotació. Comparar captures amb la versió 2.0.1. Comprovar que no es perd cap contingut, no hi ha solapaments, es pot llegir tota l'hora i tocar qualsevol emissora, i el reproductor i la navegació es mantenen. Aquesta és una proposta implementada pendent de compilació i prova visual, no una correcció ja validada en dispositiu.

### Integració posterior: abast i proves de dispositiu

La branca integrada incorpora les iteracions posteriors de rellotge (proposta H, quatre quarts en blau i estelada central, frase horària sense duplicació digital, navegació adaptativa amb rail i gest), configuració (sense tutorial, selector múltiple de durada del buffer, duplicat de volum gradual ni avís de dades mòbils), alta d'emissora amb logotip local privat i regles de retrocés a [retroces-radio.md](retroces-radio.md). L'autoria del treball s'ha conservat als commits independents. Els canvis del motor de ràdio i les alarmes no es declaren validats en Android fins que es compili i s'executi en un dispositiu.

Les alarmes tenen llibre de revisions i lliuraments obsolets rebutjats, pantalla de trucada/ajornament/aturada, canal d'alarma i gestió de permís de pantalla completa. L'ajornament de 9 min està dissenyat per persistir al llibre d'alarmes i rearmar-se després de reiniciar; vegeu [alarmes-ajornades.md](alarmes-ajornades.md). La persistència s’ha comprovat amb proves unitàries, però encara necessita una prova real abans de donar-la per validada. Continuen pendents les proves de pantalla bloquejada, direct boot abans de desbloquejar, revocació de permisos, canvi d'hora, fallada de xarxa, àudio de reserva, ginys i Android Auto. El límit de confiança del servei exportat és una revisió de seguretat independent que cal completar abans de la publicació estable.

No es modifica la versió estable 2.0.1, codi 10, etiquetes o F-Droid. S'ha lliurat una APK aïllada de proves (Nightly), no publicada a Google Play. La CI de la branca és la porta de compilació; la prova instrumentada i els casos de dispositiu físic continuen sent obligatoris abans d'una versió estable.

## Seguiment de validació — 28/12/2026

La branca de proves `2.1-dev` a `6236f5c` va superar [CI Android #12](https://github.com/filldemaia/cronos/actions/runs/52299295735): proves unitàries, lint, compilació de l'APK debug, compilació de les proves instrumentades, variant de prova R8 signada i verificació del paquet aïllat `com.filldemaia.cronos.r8test`. L'APK s'ha lliurat per a proves en dispositiu, no s'ha distribuït com a versió estable.

### Eines de desenvolupament comprovades

- **Ponytail**: skill original [DietrichGebert/ponytail](https://github.com/DietrichGebert/ponytail/tree/c01848810e995f356b91dfcf5d1d24fa8c5dda67/skills/ponytail), MIT, llegida i aplicada durant la revisió. No es requereix instal·lar-ne hooks; és una guia de treball, no un motor de proves.
- **Graphify**: [graphifyy 0.9.137](https://pypi.org/project/graphifyy/0.9.137/) executat amb `graphify update .`, extracció AST local sense IA remota. Sobre `6236f5c`: 1.550 nodes, 3.920 relacions i 73 comunitats. 48 fitxers no classificats, inclosos manifest i XML; revisió manual necessària. No s'ha compartit el graf.
- **Agent Skills**: les dues skills `.agents/skills/` tenen nom i descripció conformes a [l’especificació](https://agentskills.io/specification); s'utilitzen amb les regles d'`AGENTS.md`.
- **OmniRoute**: [projecte oficial](https://github.com/cheaper-inference/OmniRoute), necessita almenys un proveïdor/connexió configurat per fer inferència. No hi ha una ruta gratuïta autoritzada comprovada; no s'ha activat, ni s'han compartit credencials o codi, ni s'ha contractat cap servei. No és requisit de funcionament de Cronos.

Les proves que exigeixen dispositiu físic continuen relacionades a [proves-pixel-2.1.md](proves-pixel-2.1.md): fiabilitat de l'alarma amb pantalla bloquejada, reinici i permisos, ràdio i gestos, accessibilitat/TalkBack, ginys i Android Auto. Una prova unitària superada no demostra aquests comportaments en un telèfon.

### Auditoria final de regressions (codi local integrat)

- **Fiabilitat de les alarmes**: sincronitzar armat/cancel·lació amb la lectura actual del llibre d'alarmes, evitar reprogramacions consumides després d'un canvi d'hora i rebutjar fitxers WAV incomplets de reserva. 35 proves Kotlin/JUnit executades i superades; vegeu [auditoria-alarmes-final.md](auditoria-alarmes-final.md).
- **Ràdio**: impedir que una font retirada afecti la nova, tancar el buffer quan es cancel·la i mantenir els límits d'historial local. 27 proves JVM executades i superades. Comprovació dels 23 enllaços amb capçaleres HTTP (19 respostes correctes, 4 inconcloents en aquest entorn; no es declara confirmada la reproducció). Vegeu [radio-2.1.md](radio-2.1.md).
- **Interfície**: controls accessibles amb 48dp, teclat i semàntica de selecció, scroll en pantalles baixes o amb lletra gran, amplades màximes i aturada dels gestos cancel·lats sense executar un salt. Es preserva el rellotge aprovat i la distribució del reproductor en vertical amb espai. S'han afegit proves instrumentades de navegació des de MainActivity i de controls de ràdio.
- **Graphify** sobre el codi final integrat: 1.650 nodes, 4.167 relacions, 95 comunitats; 48 fitxers no classificats. Extracció local, sense IA remota. No es considera complet el graf de fitxers XML o manifest.
- **CI instrumental**: flux `cronos-emulator-ui.yml` només a `2.1-dev`, amb Android API 35 i SDK oficial, runner Linux estàndard del repositori públic. S'ha de comprovar el resultat abans de considerar les proves instrumentades superades. No equival a una prova de maquinari real.

La revisió no promet que l'aplicació sigui lliure d'errors. Els canvis s'han de validar amb la CI conjunta i les proves físiques abans de la publicació.


### Validació final del 28/12/2026 (actualització dels resultats anteriors)

- **OmniRoute 3.8.56:** prova real amb llama.cpp b9354 i Qwen2.5 0.5B Q4_K_M. La petició sintètica «2+2» ha retornat HTTP 200, resposta `4` i `x-omniroute-route-decision: local(pinned: local)`. Només connexió 127.0.0.1, sense compte de proveïdor, despesa, credencials externes ni codi de Cronos compartit; serveis de prova aturats després. Aquesta és una prova de routing, no una avaluació de la capacitat del model per programar Cronos. No és requisit de funcionament de l'app.
- **CI completa**: [#19](https://github.com/filldemaia/cronos/actions/runs/52326568366), `267b875`, proves unitàries, lint, compilacions i verificació de l'APK aïllada superades. APK Nightly d'auditoria lliurada a partir de `a901f16`, amb el mateix codi d'app (els commits posteriors només ajusten el workflow).
- **CI instrumental**: [#3](https://github.com/filldemaia/cronos/actions/runs/52326568312), `267b875`, Android 15/API 35, `connectedDebugAndroidTest`, 9 proves, 0 errors i 0 fallades. Les nou proves cobreixen el rellotge amb lletra gran, navegació de quatre destinacions i recreació de l'activitat, cancel·lació de gest de retrocés, abast dels controls en pantalla baixa amb lletra gran, selector de graella/llista accessible, gestos i rail de navegació, i dos casos d'importació privada de logotips.

Les alarmes reals amb pantalla bloquejada i reinici, reproducció i retrocés reals, TalkBack, ginys i Android Auto encara s'han de validar al dispositiu. Ni l'emulador ni les proves unitàries són una garantia d'absència d'errors. La versió estable 2.0.1 i F-Droid continuen intactes.
