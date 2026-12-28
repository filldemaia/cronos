# Cronos — instruccions per a agents de desenvolupament

- Preserva el català, la identitat visual, Android 8+, els tres ginys, la ràdio i les alarmes; sense anuncis, comptes ni analítica.
- Respecta GPL-3.0 i les fonts; no introdueixis serveis de pagament, SDK opacs ni dependències prescindibles.
- La versió 2.0.1 (codi 10), les etiquetes i la recepta F-Droid no es modifiquen en tasques de desenvolupament 2.1.
- Abans de canviar, llegeix la secció corresponent de `docs/auditoria-2.1.md` i la skill local de desenvolupament o disseny de `.agents/skills/`.
- Aplica el principi Ponytail: reprodueix el problema, fes el canvi més petit que el resolgui i prova'l. No reescriguis cap subsistema només per una mètrica.
- Graphify és ajuda local opcional per entendre dependències, no substitueix llegir manifests, recursos XML, proves i documents. No pugis el graf ni claus.
- OmniRoute només si l'usuari ha autoritzat una connexió existent i sense cost; mai cal per compilar, fer proves ni revisar codi.
- No publiquis ni toquis F-Droid sense autorització expressa. Distingeix prova real, prova històrica i revisió estàtica.
