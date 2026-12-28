# Ajornament persistent (desenvolupament 2.1)

L’ajornament d’una alarma real desa la data, el token i el rebut de l’última entrega al mateix fitxer atòmic protegit pel dispositiu que la programació. Les alarmes d’un sol cop es mantenen consumides; no es reactiven per ajornar-les. Les recurrents conserven la propera hora habitual. Dues entregues del mateix token només permeten una reproducció; una edició, baixa, eliminació o execució regular nova invalida un ajornament anterior. L’usuari pot cancel·lar l’ajornament pendent a la targeta de l’alarma.

En iniciar el procés, tornar a rebre el permís d’alarmes exactes o reiniciar el dispositiu (també abans del desbloqueig), el planificador rearma el pendent. Si l’hora ha passat fa menys de 30 minuts, l’ajornament sona com més aviat millor; més enllà s’elimina per no sonar hores després. Si no es pot armar quan l’usuari demana ajornar, l’alarma actual continua sonant. Les proves manuals són temporals i no s’han de convertir en alarmes permanents.

El receptor de botons multimèdia AndroidX deixa d’estar exportat: evita que una aplicació externa no autoritzada hi injecti ordres que s’executarien amb la identitat de Cronos. La reproducció externa legítima encara té la interfície MediaBrowser/MediaSession, restringida a controladors fiables del sistema. Referència: [Android MediaSessionManager](https://developer.android.com/reference/androidx/media/MediaSessionManager).

## Validació

Proves JVM de domini: 11 casos de la comptabilitat d’alarmes i ajornament, amb el compilador Kotlin 2.2.10 i JUnit 4.13.2. Inclouen serialització, consum únic, reinici, recurrència, termini de caducitat, edició, eliminació, cancel·lació i reintent després de fallada d'armat. Cap connexió de ràdio real.

Pendent de verificar en un dispositiu: reinici abans i després del venciment sense desbloquejar; revocació i retorn del permís exacte; editar/desactivar/eliminar durant ajornament; cancel·lar durant l’escriptura; entrega simultània regular i ajornada; notificació i pantalla bloquejada; botons físics Bluetooth, auriculars i Android Auto; app externa de test que intenti enviar una ordre directa i una emissió MEDIA_BUTTON. Les proves de domini no demostren que Android hagi lliurat totes les alarmes ni que el fabricant respecti el flux.
