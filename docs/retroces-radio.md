# Rebobinar la ràdio: una hora real, no simulada

## Situació actual

La reproducció progressiva obre un buffer de disc quan l'oient inicia l'emissora (`PlaybackService.startProgressive()`). Aquest historial comença en el moment de la connexió i no és un arxiu d'allò que ja s'ha emès. Es perd en canviar o reiniciar la font. En les connexions HLS, Media3 disposa d'informació sobre la finestra del directe, però aquest codi publica únicament la latència; un indicador de retard no demostra que la font permeti recuperar una hora.

La configuració anterior permetia 60/180/360/720 minuts i tenia 180 minuts per defecte. Això és la capacitat màxima del buffer, no la disponibilitat real. Eliminar el selector i limitar la finestra a 60 minuts no crea contingut anterior.

## Disponibilitat verificada per documentació oficial

| Emissora | Retrocedir al servei oficial | Cronos (integració autoritzada anterior a la connexió) |
|---|---|---|
| Catalunya Ràdio, Catalunya Informació (ara 3CatInfo ràdio), Catalunya Música, iCat | 3Cat documenta retrocés fins a 2 hores per als directes de TV i ràdio, subjecte a disponibilitat/drets. | No verificat que la mateixa finestra sigui accessible o autoritzada des de l'URL existent de Cronos. Enllaç oficial. |
| RAC1 | RAC1 confirma retrocés fins a una hora a l'app oficial; la pàgina de directe mostra controls de retrocés. | No verificat que la font del projecte ofereixi DVR públic integrable. Enllaç oficial. |
| RAC+1, RAC105, Flaixbac, Flaix FM, Ràdio Estel, À Punt, Ràdio Klara, IB3 Ràdio, Ona Mediterrània, Ràdio Fraga i Ràdio Arrels | No s'ha obtingut confirmació oficial d'una finestra de retrocés contínua per aquestes fonts. À Punt i IB3 ofereixen contingut a la carta separat. | No donar per compatible. |

Referències oficials:
- [3Cat: ajuda dels directes i retrocés fins a dues hores](https://www.3cat.cat/atencio/com-veure-i-escoltar/directes-per-la-web/), [disponibilitat segons drets](https://www.3cat.cat/atencio/com-veure-i-escoltar/), [condicions d'ús](https://www.3cat.cat/avis-legal/condicions-utilitzacio-del-portal/).
- [Catalunya Ràdio](https://www.3cat.cat/3cat/directes/catalunya-radio/), [3CatInfo ràdio](https://www.3cat.cat/3cat/directes/3catinfo-radio/), [Catalunya Música](https://www.3cat.cat/3cat/directes/catalunya-musica/), [iCat](https://www.3cat.cat/3cat/directes/icat/).
- [RAC1: anunci de la funció](https://www.rac1.cat/univers-rac1/20251204/308532/rac1-permet-rebobinar-radio-directe-expliquem-nova-app.html), [directe oficial](https://www.rac1.cat/directe).
- [À Punt: directe i a la carta](https://www.apuntmedia.es/directe/), [IB3: programes a la carta](https://ib3.org/retransmissio).
- [Android Media3: finestra de reproducció d'un directe](https://developer.android.com/media/media3/exoplayer/live-streaming).

## Contracte de l'app

- Una sola durada màxima de 60 minuts. L'antiga preferència desada es manté llegible i no s'elimina cap dada de l'usuari, però no s'ha d'emprar com a durada efectiva.
- La barra representa exclusivament la finestra de reproducció real d'una font autoritzada: més de 60 minuts es limita; menys de 60 es mostra tal com és; desconeguda, invàlida o no autoritzada no permet retrocedir.
- Diferenciar el retrocés disponible de la latència tècnica, de l'historial local començat en escoltar i del DVR natiu del proveïdor.
- Quan el servei oficial ofereix aquesta funció però Cronos no la pot verificar internament, mostrar l'acció clara «Obre el reproductor oficial» (en el navegador extern), no un control que promet una hora inexistent. No fer extensiva l'autorització de RAC1 a RAC105 o RAC+1.
- Una integració futura només es pot activar després de comprovar que una font ofereix **i autoritza** el DVR en reproductors de tercers. Media3 pot informar de finestra, punt per defecte i capacitat de cerca; no s'han d'obtenir URLs privades, eludir restriccions ni inferir autorització del fet que una URL respongui. No es crea cap gravador, servidor d'arxiu o captura abans d'iniciar la ràdio.
- La pàgina oficial és un enllaç de consulta/reproducció, no un endpoint ni un motiu per automatitzar la còpia del contingut protegit.

`RadioRewindPolicy.MAX_MINUTES` i `MAX_DURATION_US` defineixen el límit fix; `window(startUs, liveEdgeUs, authorized)` només calcula el rang real amb metadades i `officialPage(stationId)` exposa les pàgines oficials verificades. Aquest mòdul no obté ni grava àudio.

## Proves

Proves deterministes amb timestamps sintètics: dues hores autoritzades → una hora màxima, 5 minuts → 5 minuts, font no autoritzada → cap retrocés encara que el web oficial l'ofereixi, dates invàlides/finestra buida → cap retrocés, enllaços oficials explícits i cap enllaç de rewind inferit per a altres emissores. En la integració cal validar també l'estat «directe» sense finestra, el canvi a font de reserva, límits en seek, tornar al directe i una preferència antiga de 720 minuts. Cap prova requereix descarregar música, capturar emissions o reconstruir programes; només fonts sintètiques o material proporcionat per l'usuari autoritzat.

La verificació funcional a l'app queda pendent de compilació/CI i de proves amb material sintètic. No s'ha verificat el retrocés dels endpoints interns ni reproduït cap àudio durant l'auditoria.

## Integració de la branca 2.1-dev

El motor ja existent de buffer progressiu passa de 3 hores per defecte a un màxim fix d'1 hora durant l'escolta. El camp de preferència antic es conserva per compatibilitat. Els salts i la finestra visible es limiten als fotogrames encara disponibles; les cerques a l'índex ja no necessiten copiar-lo sencer cada segon. En HLS no s'ofereix retrocés mentre no hi hagi una integració DVR autoritzada i validada: els controls de salt estan desactivats i la capacitat no s'anuncia al MediaSession ni a la notificació. La latència tècnica del directe no s'utilitza com a prova d'historial. El reproductor complet mostra un explicació i permet obrir els serveis oficials verificats; també ofereix aquest enllaç al menú quan hi ha buffer local.

Això no és la implementació de DVR anterior a la connexió dins Cronos per a totes les emissores. L'enllaç oficial és l'alternativa legítima, i el buffer existent es limita, no s'amplia ni incorpora un nou sistema de captura.

## Indicador de directe i salts (feedback de la Nightly)

- L'estat d'escolta explícit és `LIVE`, `DELAYED` o `PAUSED`: no es recalcula a partir del marge variable del descodificador. En directe, la barra del reproductor complet, minireproductor, notificació i MediaSession és al final; la posició real es conserva separadament per calcular l'hora d'escolta amb segons (`HH:mm:ss`). Aquesta hora és una estimació, no una marca temporal certificada de l'emissora.
- Un salt deliberat enrere, fins i tot inferior a dos segons, o una pausa mostra la posició real. Reprendre després de pausar una font amb historial conserva la posició; un salt endavant que arribi al límit retorna al mode directe; «Torna al directe» reprèn l'escolta i utilitza un marge de 2,5 s de dades disponibles per al descodificador. Una reconnexió no pot conservar l'historial perdut, però no ha d'anul·lar una pausa explícita.
- El primer fotograma de reproducció d'una connexió en directe es tria prop del final de la finestra, no necessàriament al principi d'un bloc de dades enviat de cop pel servidor. La selecció del lliscant conserva una posició absoluta mentre creix la finestra i s'acusa recepció mitjançant una revisió de seek; no es compara un percentatge mòbil amb una tolerància que pot arribar a 36 s en una hora.
- No apareix nou historial a HLS ni s'amplia la retenció; s'han creat proves deterministes d'estat, límits i seek amb timestamps sintètics. Cal comprovar amb l'app compilada i una font de prova autoritzada que els salts reals reprenen el so, que la pausa no es perd en reconnectar i que el botó de directe no oscil·la en condicions de xarxa variable.

## Revisió del 29/12/2026 — abans de connectar-se

RAC1 confirma una hora de retrocés també al [web oficial](https://www.rac1.cat/univers-rac1/20260205/322510/rac1-reformula-plataforma-podcasts-radio-carta-situa-rac-1-segon-canal-digital-l-emissora.amp.html). RAC+1 és el segon canal digital amb emissions alternatives: no és una garantia d’una emissió retardada una hora. 3Cat continua documentant fins a dues hores al reproductor oficial. No s'ha identificat cap API pública documentada que autoritzi integrar aquest historial a Cronos.

Els arxius de programes poden ser una alternativa de consulta: [RAC1 a la carta](https://www.rac1.cat/a-la-carta), [3Cat arxiu sonor](https://www.3cat.cat/catradio/arxiu-sonor/), [RAC105 podcasts](https://www.rac105.cat/podcasts), [Ràdio Estel a la carta](https://www.radioestel.cat/radio-a-la-carta/), [IB3 Ràdio](https://ib3.org/radio). Els blocs horaris publicats depenen de la disponibilitat de cada programa i no constitueixen una finestra contínua. Tampoc es pot inferir una hora de DVR del nom d'una URL HLS. Es manté el límit real de l'historial local i l'accés al reproductor oficial: cap emissió comercial s'ha capturat ni descarregat per aquesta revisió.
