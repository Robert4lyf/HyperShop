# Prototype

Open `index.html`. It is one file: no network, no libraries, nothing saved.

`#scene=meals&w=320&text=200&theme=dark&bare=1` opens one state; the names are `SCENES` in `src/app.js`.

`../addendum/index.html` is the same with `src/days.js` and `src/days.css` laid over it.

To change it, edit `src/`, then from `src/`:

```bash
python3 build.py <@material-design-icons/svg 0.14.15> ../../../../../android/app/src/main/res/font
node ../tests/flows.js
node ../tests/flows.js --days
node render.js && node render-days.js && python3 squash.py
```

Needs Python with fonttools, brotli, Pillow and imagequant, and Node with Playwright's Chromium.
Font: Plus Jakarta Sans (SIL Open Font License 1.1), from the app. Icons: Material icons by Google (Apache License 2.0).
