# Revisió final de les alarmes (base 6236f5c)

Revisió estàtica de manifest, receptors, servei exportat, intents immutables, ledger protegit, ajornaments, tons i permisos. S'ha mantingut la versió estable, l'identificador, la recepta F-Droid, els recursos gràfics i les pantalles de ràdio/rellotge.

Correccions:
- La cancel·lació d'una alarma que ha quedat desactivada o que s'ha eliminat torna a consultar el ledger i comparteix el bloqueig del registre amb l'armat. Això evita cancel·lar una alarma que l'usuari acaba d'activar durant el rearmament d'inici.
- L'armat no accepta una configuració editada o una execució ja consumida; una alarma d'un sol cop valida també la data exacta rebuda.
- Després d'un canvi d'hora cap enrere, la propera execució recurrent es calcula després de l'última entrega consumida, per no armar un instant que el ledger rebutjaria i deixar l'alarma sense una pròxima execució. Una hora invàlida d'una programació antiga es marca sense execució en lloc de fer fallar tot el rearmament.
- Un intent extern amb extres malformats no ha de provocar excepció al control d'accés del servei exportat.

Proves de domini amb Kotlin 2.2.10 i JUnit 4.13.2: 15/15, incloent les 11 proves prèvies de ledger/ajornament, casos nous de l'armat/cancel·lació obsolets, execució d'un sol cop no coincident, canvi d'hora cap enrere i hora invàlida. No equival a executar AlarmManager o a validar les intercalacions reals de fils en un dispositiu.

Riscos pendents de verificació real: permís i canal d'alarma a pantalla completa (especialment quan ja sona una ràdio o una altra alarma), proveïdor dels tons del sistema abans del desbloqueig, focus d'àudio en una trucada i Bluetooth, entrega de les alarmes direct boot, prova d'una app externa no fiable i Android Auto. Una configuració de dues alarmes simultànies utilitza un únic servei d'àudio; cal verificar que el comportament és estable. Cal provar també emmagatzematge inaccessible i revocació del permís exacte. La garantia del sistema no es pot verificar amb una simple existència d'un PendingIntent.

Segona correcció: el WAV d'emergència només es reutilitza si té la longitud i la capçalera RIFF/WAVE esperades; la generació es publica amb un moviment atòmic després de comprovar-la. Una interrupció no deixa un to incomplet assignat permanentment. Proves JVM addicionals: 3 casos de fitxer sintètic (truncament, interrupció, capçalera corrupta) i 4 casos existents de cadena de fallback, 7/7 correctes. El conjunt ampliat d'alarma i horaris (incloent DST, ometre/restaurar i rearmat) ha passat 28/28.
