---
name: cronos-design-review
description: Auditar i polir Cronos amb jerarquia, simplicitat, feedback i accessibilitat inspirats en Apple HIG, sense deixar de ser una app Android nativa.
---

- Comença per les captures reals de `docs/captures/pixel-8/` i `docs/captures/tab-s9/`, comparant telèfon, tauleta i orientació.
- Elimina fricció abans d'afegir efectes; mantén l'estil propi, Material3, el comportament Enrere d'Android i els controls del sistema.
- Prioritza la tasca actual, mantén títols i accions visibles, evita solapaments i limita l'amplada del contingut en pantalles grans. No copiïs crom ni gestos d'iOS.
- Respecta àrees tàctils Android de 48dp, TalkBack, escala de font, contrast, estats seleccionats i feedback d'errors. No comuniquis informació només amb el color.
- Animacions discretes, reversibles i interrompibles; la funcionalitat no depèn de l'animació.
- Compara captures abans/després i prova en mides compactes, mitjanes i expandides, en vertical i horitzontal.

Referències: [Apple HIG](https://developer.apple.com/design/human-interface-guidelines/), [Android Compose Accessibility](https://developer.android.com/develop/ui/compose/accessibility/api-defaults), [apple-design skill (Emil Kowalski)](https://github.com/emilkowalski/skills/tree/main/skills/apple-design).
