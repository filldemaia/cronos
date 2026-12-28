# Cronos 2.1 — pla de comprovació real en Pixel

**Aquesta és una llista pendent, no un informe de proves superades.** La CI de la branca `2.1-dev` executa unit tests, lint debug, compila el paquet debug, el seu APK instrumentat i la variant optimitzada `releaseTest`. L'únic artefacte descarregable del workflow és l'APK **cronos Nightly**, paquet `com.filldemaia.cronos.r8test`, signat amb la clau debug d'aquell runner; la CI verifica el paquet i la signatura abans de pujar-lo. Es conserva 7 dies, no crea una release ni publica a Play/F-Droid. La variant debug i l'APK instrumentat es compilen, però no s'ofereixen com a descàrrega ni es declaren executats al dispositiu.

## 1. Instal·lació aïllada i evidència

- [ ] Descarregar `cronos-nightly-<commit>-<intent>` de la pestanya Actions només quan el run del commit objectiu sigui verd. Descomprimir i comprovar que el fitxer sigui `app-releaseTest.apk`. Registrar commit, run, model Pixel, versió d'Android i data.
- [ ] Instal·lar cronos Nightly al costat de l'app estable. No desinstal·lar Cronos de Play/F-Droid, no substituir-la ni esborrar-ne les dades. Confirmar paquet aïllat `com.filldemaia.cronos.r8test`.
- [ ] ADB opcional, només en un dispositiu de proves autoritzat: `adb install --user 0 app-releaseTest.apk`; obrir `adb shell am start --user 0 -n com.filldemaia.cronos.r8test/com.filldemaia.cronos.MainActivity`. Depuració USB no cal si s'instal·la l'APK manualment. Registrar errors d'instal·lació sense passar per sobre d'una incompatibilitat de signatura.
- [ ] Els runners són efímers: la clau debug pot ser diferent cada execució. No fer servir `adb install -r` entre dos APK de CI sense verificar la mateixa signatura. No exportar ni compartir claus. Per actualitzar una Nightly anterior, fer una prova amb dues builds signades amb la mateixa clau local de proves; no desinstal·lar-ne dades necessàries per provar migració.
- [ ] Arrencada en fred i després de sortir de recents; quatre pestanyes, sense fallada de Room/WorkManager/R8; cap tutorial d'inici. Diferenciar sortir de recents d'una aturada forçada (Android pot cancel·lar alarmes quan força l'aturada).

## 2. Rellotge, navegació, configuració i ginys

- [ ] Rellotge tradicional i digital visibles i coherents, canvi de minut/segons, data i tema. Provar frase llarga, mida mínima/màxima, orientació vertical/horitzontal i font del sistema 100%, 130% i 200%; després restaurar configuració personal del Pixel. Repetir pantalla gran o tauleta si disponible.
- [ ] Canvi de pestanya tocant icones i lliscant; no canvia de pestanya quan s'arrossega un slider. TalkBack identifica seccions, selecció, accions i estats. Sense solapaments ni retalls, graella i configuració accessibles.
- [ ] Configuració no mostra el selector 1/3/6/12 h, duplicat de volum gradual ni avís de dades mòbils. Els salts de segons, permisos, volum gradual de **cada alarma** i ajustos existents es mantenen. Tancar i reobrir: es conserven els canvis.
- [ ] Crear i eliminar una emissora de prova amb una imatge sintètica pròpia, sense permís general de fotos; logotip visible després de reobrir. Imatge massa gran, invàlida i cancel·lació donen feedback; no se'n desa cap còpia parcial.
- [ ] Afegir i redimensionar els tres ginys de la Nightly (Hora, Senyera i Data i Hora) en una pantalla de prova autoritzada; actualització de minut/data, clic i configuració. Esborrar només els ginys de prova.

## 3. Ràdio i retrocés (sense capturar emissions)

- [ ] Usar una font sintètica o material propi/autoritzat de prova, no enregistrar ràdio externa. Reproducir, pausa, represa, canvi de font, notificació i retorn al directe; verificar que no es perd el control.
- [ ] En una connexió amb historial real autoritzat de 5 minuts, la finestra no promet 60; el límit d'historial existent no supera 60 minuts, els salts es limiten al rang i el canvi de font elimina la finestra antiga. Provar una preferència antiga de 720 minuts en la migració.
- [ ] En una font sense historial verificat, controls de salt desactivats, explicació visible i cap botó de retrocés a notificació. La latència de l'HLS no és un DVR.
- [ ] Per RAC1 i les quatre emissores de 3Cat, comprovar que «Obre el reproductor oficial» obre exclusivament el domini i l'enllaç verificats. No iniciar automàticament reproducció ni capturar contingut. Retornar a Cronos; la finestra interna no afirma recuperar l'hora anterior a la connexió. Per altres fonts no s'inventa cap suport DVR.
- [ ] Escenari de xarxa: font sintètica temporalment inaccessible, sense Wi-Fi (només si no interromp l'ús personal), missatge/fallback i recuperació. No fer proves de trànsit o enregistrament amb música protegida.

## 4. Alarmes i pantalla bloquejada (prioritat abans de publicar)

Fer aquestes proves amb dades i horaris de prova de Nightly, volum segur i sense alarmes personals properes. Registrar hora prevista, primer so del to local i desviació real; no validar només perquè aparegui una notificació. Autorització específica abans de reiniciar o alterar la connectivitat del dispositiu.

- [ ] Permisos exactes, notificacions, pantalla completa (Android 14+) i estalvi bateria: concedir, revocar, provar estat i guia de resolució, tornar a concedir. Sense permís, l'app ha d'avisar que no pot garantir l'alarma ni mostrar-la com a realment armada.
- [ ] Crear alarma única de so del sistema a +2 min; guardar, editar i provar amb app oberta i segon pla. Confirmar reproducció audible, vibració si activada, volum/fade, pantalla d'alarma, aturar i desaparició de l'alarma única. No ha de tornar a sonar.
- [ ] Amb PIN i pantalla apagada almenys 15 min i estalvi/Doze (prova també després d'una nit en dispositiu de proves), verificar so a l'hora i pantalla bloquejada: ajornar 9 min, torna a sonar, aturar; cap notificació antiga ha de controlar una alarma nova. Quan manca permís de pantalla completa, verificar que la notificació d'alarma és accessible i el to continua.
- [ ] Alarma de ràdio amb font sintètica autoritzada: arrencada a l'hora, si la connexió falla to local audible; continuar com a multimèdia converteix la sessió sense comportament residual d'alarma. Provar canvi de font/rebuig de xarxa i que aturar silencia. No capturar ni escoltar música protegida durant les proves automatitzades.
- [ ] Reinici amb alarma estable futura i PIN: esperar el dispar **abans de desbloquejar**; després desbloquejar i comprovar que la consumida no ressuscita, que les recurrents conserven programació, i que cap esborrada/edició antiga es dispara. Test de canvi hora/zona (restaurar després) i rearmament.
- [ ] Ajornament persistent: reiniciar amb un ajornament de 9 minuts pendent; verificar que es rearma abans del desbloqueig, que sona una sola vegada i que es pot cancel·lar. Provar retard de fins a 30 minuts i caducitat posterior, segons [les notes d'alarmes ajornades](alarmes-ajornades.md). La persistència està implementada; la prova física és pendent.
- [ ] Eliminar totes les alarmes i emissores temporals, parar qualsevol so, verificar «Cap alarma» o únicament alarmes Nightly previstes. No modificar alarmes de l'app estable.

## 5. Migració i porta de publicació

- [ ] Prova real de migració de 2.0.1 a desenvolupament amb dues Nightly locals de **mateix paquet i mateixa signatura de proves**: crear una alarma única, una recurrent, una desactivada, configuració, emissora pròpia i tres ginys; instal·lar la nova build sobre l'antiga sense esborrar dades. Comprovar configuració, alarmes, ginys i emissora després de reobrir/reiniciar. Provar també dada protegida/direct boot consumida abans de desbloquejar.
- [ ] La Nightly aïllada no demostra migració del paquet real de Play. Quan s'autoritzi una release candidata amb codi de versió vàlid, provar un update real pel canal intern de Play en un dispositiu de proves amb el paquet original. No fer-lo amb l'APK de CI.
- [ ] Revisió pendent de confiança de servei exportat i intents, proves d'alarmes, accessibilitat i Android Auto. Repassar Lint i errors R8, comprovar l'AAB signat només en procés de release autoritzat, i no promocionar res a producció fins a superar portes. F-Droid !58198 i les etiquetes existents no es toquen.

## Sobre les proves instrumentades

Els tests Compose i importació d'imatge sintètica es poden executar amb `./gradlew connectedDebugAndroidTest` en un emulador/dispositiu de proves; no cal reproduir cap emissió real. S'ha mantingut la CI mínima d'assemblatge perquè GitHub no garanteix virtualització imbricada als runners estàndard i aquest workflow no ha verificat que KVM funcioni. Afegir un job d'emulador opcional només quan es pugui validar l'acceleració, amb límit de temps i sense accés a emissions externes. Compilar els tests no equival a executar-los.

Referències: [notes 2.0.1 i variant R8](publicacio-2.0.1.md), [GitHub: runners i virtualització](https://docs.github.com/en/actions/concepts/runners/github-hosted-runners), [GitHub: ús i costos](https://docs.github.com/en/actions/concepts/billing-and-usage), [upload-artifact](https://github.com/actions/upload-artifact/tree/v4.6.2), [Android emulator CLI](https://developer.android.com/studio/run/emulator-commandline).
