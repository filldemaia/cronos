---
name: cronos-development
description: Revisar i implementar una millora de Cronos preservant el funcionament de les alarmes, la ràdio, la privacitat i el flux de publicació.
---

1. Revisa l'auditoria i els casos d'ús que travessa el canvi. Consulta el graf local quan existeixi, i comprova les relacions al codi.
2. Redueix abast, reprodueix l'error i afegeix proves deterministes abans d'una correcció de domini. Respecta cancel·lació, permisos, direct boot i dades persistides.
3. No canviïs el codi de versió, ID, signatura, tag ni recepta F-Droid.
4. Executa `./gradlew testDebugUnitTest lintDebug assembleDebug`. Quan calgui verificar R8, usa la variant releaseTest isolada, no desinstal·lis l'app real ni modifiquis les seves dades.
5. Les alarmes necessiten proves en dispositiu físic amb pantalla apagada, sense xarxa, reinici abans de desbloquejar, canvi d'hora i permisos revocats. Un resultat estàtic no equival a una prova.
6. Informa de canvis, proves executades, errors reals i punts pendents. No publiquis automàticament.
