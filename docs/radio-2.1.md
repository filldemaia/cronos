# Ràdio 2.1: comprovació de connexions i fluïdesa

Auditoria del 28/12/2026 amb `HEAD` HTTP (cap byte d'àudio descarregat) i pàgines oficials. **19 de les 23 adreces** del catàleg actualitzat van retornar 200 amb tipus d'àudio o llista HLS. Les altres quatre van retornar 400 a través del proxy de l'entorn de prova (també amb HTTP/1.1); aquesta resposta no demostra una emissora apagada ni un problema a Android. No s'ha reproduït cap emissió ni verificat l'estabilitat sonora al telèfon. No s'han canviat les antigues dates `verified` per no confondre comprovació de capçaleres amb una prova d'àudio.

| Emissora | Resultat de les adreces del catàleg |
|---|---|
| Catalunya Ràdio | 200 AAC (56 kbps), 200 HLS |
| Catalunya Informació | 200 AAC (56 kbps), 200 HLS |
| Catalunya Música | 200 AAC (56 kbps), 200 HLS |
| iCat | 200 AAC (56 kbps), 200 HLS |
| RAC1 | URL directe sol·licitat: primer intent timeout, segon 200 MP3 (128 kbps); alternatives del distribuïdor 302→200 MP3 i AAC+ |
| RAC1 +1 | 302→200 MP3 (96 kbps) |
| RAC105 | 302→200 MP3 i AAC+ (128 kbps) |
| Flaixbac | 302→200 AAC (125 kbps) |
| Flaix FM | 302→200 AAC (125 kbps) |
| Ràdio Estel | 400 (proxy de proves); [web oficial](https://www.radioestel.cat/en-directe/) continua referenciant exactament l'adreça existent |
| À Punt Ràdio | 200 llista HLS (no s'han consultat fragments d'àudio) |
| Ràdio Klara | 400 (proxy de proves); el [reproductor oficial](https://www.radioklara.org/radioklara/) publica exactament aquesta adreça |
| IB3 Ràdio | 400 (proxy de proves); el [directe oficial](https://ib3.org/directe?c=radio) i el seu [script del reproductor](https://ib3.org/wp-content/themes/IB3/directe_2/script.js?x90032&v=1.12) publiquen exactament aquesta adreça |
| Ona Mediterrània | 200 MP3 (128 kbps) |
| Ràdio Fraga | 200 MP3 (128 kbps), adreça HTTP existent |
| Ràdio Arrels | 400 (proxy de proves); la [web oficial](https://www.radioarrels.cat/) referencia l'adreça HTTP existent |

**RAC1.** Primera adreça exacta `https://28973.live.streamtheworld.com/RAC_1.mp3`. Es conserven les alternatives existents del distribuïdor StreamTheWorld, que fan redirecció a un node disponible i han respost correctament. No s'han fixat nodes temporals retornats en altres redireccions, ni URLs amb tokens temporals. Els quatre casos inconclusius continuen referenciats exactament a les fonts oficials. Cal prova real en dispositiu, no un servidor intermedi que podria afegir latència i un punt de fallada. Els URL progressius de 3Cat anunciats com `.mp3` responen `audio/aac`: cal detectar el format per capçaleres/contingut i no només per extensió. La connexió de Catalunya Informació és reachable; no es pot atribuir el problema d'alarma a un URL mort a partir d'aquesta prova.

## Fluïdesa i diagnòstic

L'indexador MP3/AAC abans es podia fixar en una falsa capçalera al començament; ara exigeix dues capçaleres contigües vàlides, conserva els fragments incomplets i accepta el sync MP3 MPEG-2.5. Proves de capçaleres sintètiques, sense àudio real. La cerca temporal ja utilitza indexos directes a `ArrayDeque` i cerca binària O(log n) sense copiar tots els fotogrames. `firstFrameAtOrAfterOffset()` permet al servei actualitzar el progrés sense fer una còpia completa de la línia temporal en cada tick. Aquest canvi no és una mesura de rendiment en dispositiu ni una garantia que les emissions siguin fluides.

## Logotips d'emissores personalitzades

El selector de documents Android només concedeix accés a la imatge triada; no afegeix permisos de fotos ni d'emmagatzematge. Es copia localment en un fitxer privat, es limita l'entrada a 12 MB i es torna a codificar PNG amb el costat màxim de 512 px, sense metadades ni referència a l'URI original. Les pantalles mostren el fitxer si existeix i les inicials si no. En eliminar l'emissora s'elimina també la còpia. El nom del fitxer ni la imatge es mirallen a l'emmagatzematge previ al desbloqueig. Les proves instrumentades utilitzen una imatge sintètica i comproven import, reducció, persistència independent del fitxer original, eliminació i camins invàlids. Cal executar-les a Android.

## Verificació de desenvolupament

El compilador Kotlin 2.2.10 oficial i JUnit 4.13.2 han executat **10 proves JVM superades**: `AudioFrameIndexerTest` (5), `FrameTimelineTest` (3) i `StationTest` (2, amb el plugin oficial de serialització). El wrapper Gradle no s'ha pogut descarregar des de la JVM (`java.net.SocketException: Network is unreachable`); no hi ha SDK Android ni emulador a l'entorn. No s'han executat `lintDebug`, `assembleDebug` ni les proves instrumentades. Cal verificar el selector real, la persistència del logotip, la fluïdesa de les emissores i les alarmes amb pantalla apagada al dispositiu abans de publicar la versió.

## Revisió final del 28/12/2026 (base 6236f5c)

- Segona passada `HEAD` sense llegir àudio: s'han tornat a confirmar 19 de 23 adreces amb `200` i tipus d'àudio/HLS, després de reintentar a baixa concurrència els timeouts del proxy. Catalunya Informació i les altres tres fonts 3Cat progressives indiquen `audio/aac` (56 kbps, `icy-metaint: 0`); RAC1 directe demanat indica MP3 128 kbps. Estel, Klara, IB3 i Arrels continuen amb `400` des del proxy, però les adreces ja s'han contrastat amb les webs/reproductors oficials. No es pot declarar ni una fallada real ni una reproducció audible a partir d'aquestes capçaleres. No es canvien URL ni s'afegeix proxy.
- S'han rellegit les referències oficials de [3Cat (fins a 2 h)](https://www.3cat.cat/atencio/com-veure-i-escoltar/directes-per-la-web/) i [RAC1 (fins a 1 h)](https://www.rac1.cat/univers-rac1/20251204/308532/rac1-permet-rebobinar-radio-directe-expliquem-nova-app.html). No acrediten una API/DVR autoritzat per a Cronos ni drets per crear arxius d'emissions. Es manté el límit d'una hora màxima del buffer existent durant l'escolta i els enllaços oficials quan cal historial anterior. No hi ha cap captura nova ni gravació externa.
- En revisar el cicle de vida, s'ha reproduït amb dades sintètiques el cas d'un buffer tancat amb dades pendents: abans podia intentar llegir un fitxer tancat i generar un error de reproducció obsolet. També s'ha cobert l'obertura cancel·lada mentre canvia l'emissora: ara el recurs es tanca abans que el següent intent pugui reutilitzar la ruta privada. Es retira l'antiga font del descodificador i es descarten els esdeveniments de player mentre el nou intent encara no té font pròpia, amb l'historial no disponible netejat. La cadena de seguretat d'alarmes i el seu programador no es modifiquen.
- 27 proves JVM (Kotlin 2.2.10/JUnit 4.13.2) superades, incloses quatre noves proves de tancament, cancel·lació i separació d'intents. Són proves de domini, no un assaig real del motor Media3 al telèfon. Cal repetir la CI Android completa i verificar en dispositiu, amb font sintètica/autoritzada, connexió, canvi ràpid d'emissora, pausa/reconnexió, salts, retorn directe i pantalla apagada. No es pot certificar el 100% d'aquests escenaris només amb proves JVM.
