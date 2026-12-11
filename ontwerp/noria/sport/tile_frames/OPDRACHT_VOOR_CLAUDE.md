# Opdracht voor Claude

Gebruik `NORIA_TegelKaders` als uitbreiding op het bestaande NORIA-thema in mijn Android TV-app. Lees README_CLAUDE.md en ASSET_MANIFEST.json. De afbeeldingen in `previews/` tonen de echte overlays; `references/` bevat de goedgekeurde sfeerbeelden.

Vervang uitsluitend voor NORIA de huidige simpele tegelranden door de nieuwe messingkaders. Gebruik Compass voor de normale content, Leather voor utility/smart home en Map Corners spaarzaam voor uitgelichte content. Gebruik de passende verhouding per bestaande tegel en behoud de bestaande afmetingen. Houd rekening met de transparante buitenmarge van 24 bronpixels; zet frame en content op hetzelfde middelpunt, clip alleen de content en laat de focusgloed vrij.

Maak onderscheid tussen normaal, actief/aan, D-pad-focus, actief+focus en disabled. Gebruik de status uit de bestaande app, geen fictieve actieve toestand of voortgang. De actieve tegel behoudt zijn kleine gouden markering terwijl een andere tegel focus krijgt. Alleen de gefocuste tegel krijgt een heldere gouden rand. Laat de overlay geen interactie, focus of stream openen. Behoud alle huidige functies, menu, loading, andere thema's en performance-optimalisaties. Geen dubbele focusranden, schaal of streams. Gebruik bij voorkeur de PNG's uit drawable-nodpi; SVG is bronmateriaal.

Analyseer de huidige tegelcomponenten en leg vast welke bestanden worden gewijzigd. Implementeer via een herbruikbare thema-afhankelijke component, test op verschillende formaten, voer een lokale debugbuild uit en toon screenshots met actief en focus op verschillende tegels. Publiceer geen nieuwe release zonder toestemming.
