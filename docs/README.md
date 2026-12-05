# Documentation

| Dossier | Contenu |
| --- | --- |
| `modele/` | `modele.md` (requêtes → agrégats, index, comparaison relationnel), `architecture.md` (schéma des composants) |
| `rapport/` | `rapport.md` (source), `rapport.pdf` (24 pages, livrable) |
| `presentation/` | `presentation.md` (plan), `slides.json` (contenu structuré), `presentation.pptx` (14 diapositives), `presentation.pdf` (export) |
| `tools/` | `build_pdf.py` — reconstruit le rapport et l'export PDF des diapositives |

## Reconstruire les livrables

```bash
pip install reportlab            # rendu PDF
python3 docs/tools/build_pdf.py  # rapport + presentation PDF

pip install python-pptx
python3 docs/presentation/build-pptx.py .   # presentation.pptx depuis slides.json
```

Le rapport est rédigé en Markdown puis converti : les tableaux, blocs de code, listes et
titres sont rendus par ReportLab, avec sommaire automatique et pagination.

> Le PDF du rapport fait 24 pages, dans la fourchette 20–35 imposée. Les contenus qui
> dépendent d'une exécution réelle sont mesurés (index, concurrence, volumes) ou
> explicitement signalés comme restant à produire (expérience de panne, `scripts/panne.sh`).

## Pourquoi deux formats pour la présentation ?

- `presentation.pptx` : support modifiable et projetable, 14 diapositives, une idée par
  diapositive, conforme au plan du rapport.
- `presentation.pdf` : export de secours (même contenu), utile si PowerPoint n'est pas
  disponible pendant la soutenance.
