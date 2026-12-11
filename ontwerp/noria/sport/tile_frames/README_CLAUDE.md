# NORIA — Tile frame extension 1.0

Aanvulling op `NORIA_Claude_Bouwpakket.zip`, uitsluitend voor de tegelkaders. De oorspronkelijke NORIA huisstijl, kleuren, menu, loading, navigatie en functionele architectuur blijven intact. Gebruik deze assets in plaats van de eenvoudige `assets/ui/cards/landscape_*` en `poster_*` kaders uit het eerdere pakket, uitsluitend wanneer het NORIA-thema actief is. Voeg de nieuwe assets toe onder een aparte namespace (bijv. `noria_tile_...`). Verwijder andere thema's niet.

## 1. Ontwerprichting

Antieke instrumentpanelen, messing, donker leer, cartografische hoekstukken. De inhoud blijft de hoofdrol spelen. De twee goedgekeurde AI-conceptplaten staan in `references/`; de werkelijke herbruikbare kaders zijn nieuw ontworpen vector- en rasterinterpretaties van die beelden, geen pixel-identieke uitsnedes. De previews tonen de echte assets. Voorbeeldfoto's zijn alleen ter illustratie, nooit hardcoderen in de app.

| Stijl | Gebruik | Uitwerking |
|---|---|---|
| `compass` (standaard) | favoriete zenders, Live-kaarten, films, series, sport, reguliere content | dunne messingrand, kleine hoekgravures en studs |
| `leather` | smart home, energie, afval, auto, informatie-/statuskaarten | iets steviger donkere leren instrumentrand, messingaccent |
| `map_corners` | hero, grote uitgelichte content, speciale collecties | cartografische messing hoekplaten en een slanke rand |

Niet elk klein EPG-vak, lijstitem of zoekresultaat van ornamenten voorzien. Gebruik daar bestaande eenvoudige NORIA-tokens en focusrand. Geen zware rand om elk subelement van een tegel. Voor compacte tegels mag Claude een eenvoudige dunne messinglijn kiezen als de details bij de werkelijke afmeting niet leesbaar zijn. Geen thema-decoratie over de full-screen videospeler plaatsen.

Palet uit oorspronkelijke NORIA-brief: achtergrond #100E0B, leer #302318, messing #BC914F, goud #E8BD70, lichte focusrand #FFE0A0, diep emerald #203C35, primaire tekst #F5E9D1. De geselecteerde kaders hebben een vooraf gerenderde warme gloed. Geen extra runtime glow over dezelfde rand.

## 2. State-model (actief en focus zijn onafhankelijk)

| enabled | active | focused | asset |
|---|---|---|---|
| ja | nee | nee | `normal` |
| ja | ja | nee | `active` |
| ja | nee | ja | `focused` |
| ja | ja | ja | `active_focused` |
| nee | ongeacht | ongeacht | `disabled` |

- `active` is een echte persistente, domeinspecifieke toestand: bijv. lamp aan, huidige actieve keuze of huidige zender, alleen indien de bestaande app dit onderscheid kent. Niet alle favoriete zenders, niet alle films met kijkvoortgang en niet iedere bezochte tegel als actief behandelen. De kleine gouden markering met ruit onderaan is een statusindicator, GEEN voortgangsbalk. Werkelijke kijkvoortgang blijft een onafhankelijke runtime balk binnen de content.
- `focused` is uitsluitend de actuele afstandsbediening-focus. Alleen die tegel krijgt de heldere goudgloed; actief maar ongefocust blijft warm en rustig. D-pad verplaatst focus zonder afspelen, schakelen of route wijzigen. OK voert de bestaande actie één keer uit.
- `active_focused` combineert beide; niet twee beelden over elkaar leggen. `disabled` heeft prioriteit en toont gedimd messing zonder glow; dim de content afzonderlijk (bijv. donkere overlay alpha 0.45–0.55) en blokkeer bestaande acties; gebruik bestaande focusability en toegankelijkheidssemantiek voor disabled.
- Drukfeedback: eventueel korte schaal 0.985 of alpha-feedback van 70–100 ms, geen aparte asset nodig. Focus scale 1.025–1.04 (richtwaarde 1.03), 120–180 ms ease-out, zonder reflow. Niet forceren wanneer de bestaande TV-component zelf al schaalanimatie toepast. Geen dubbele focusrand of dubbele schaal. Reduced motion: schaal uit, focusrand behouden. Geen oneindige glansanimatie.

```kotlin
fun frameState(enabled: Boolean, active: Boolean, focused: Boolean): String = when {
    !enabled -> "disabled"
    active && focused -> "active_focused"
    focused -> "focused"
    active -> "active"
    else -> "normal"
}
```

Gebruik de bestaande Compose/TV focus-state als bron; geen eigen tweede focus manager. Gebruik stabiele LazyRow/LazyGrid keys en bestaande focus restoration. Behoud scrollpositie, back, contextmenu's en alle huidige handlers.

## 3. Assetmapping en afmetingen

Elke stijl heeft 5 verhoudingen × 5 toestanden, steeds PNG (RGBA) én SVG. 75 ontwerpen, 150 bestanden. PNG is de aanbevolen runtime asset; SVG is de aanpasbare bron en bevat gradients, dus niet blind converteren naar Android VectorDrawable. Alle frames hebben een 24 px transparante buitenmarge rond de logische content. Per verhouding zijn alle staten exact gelijk qua canvas, hoekradius en contentpositie. Het centrale beeldgebied is transparant; alleen de smalle rand/hoekdetails kunnen op de buitenste contentpixels liggen.

| Ratio map | Logische content W×H | PNG canvas | Content rect x,y,w,h | Hoekradius bron |
|---|---:|---:|---:|---:|
| landscape | 480×270 | 528×318 | 24,24,480,270 | 18 px |
| poster | 320×480 | 368×528 | 24,24,320,480 | 18 px |
| square | 480×480 | 528×528 | 24,24,480,480 | 18 px |
| wide | 960×420 | 1008×468 | 24,24,960,420 | 22 px |
| utility | 600×640 | 648×688 | 24,24,600,640 | 22 px |

`ASSET_MANIFEST.json` is machineleesbare bron voor alle paden en geometrie. Voorbeeld: `assets/compass/landscape/focused.png`. Bij kopiëren naar `res/drawable-nodpi` gebruik unieke namen, bijvoorbeeld `noria_tile_compass_landscape_focused.png`. Maak een expliciete mapping naar `R.drawable` per style/ratio/state of hergebruik de bestaande asset loader. Geen dynamische resource-lookup per recompositie. Importeer alleen benodigde PNG's naar runtime; houd SVG, previews en referenties buiten APK. Vermijd extra duplicaten en zware dependencies.

## 4. Correct plaatsen (belangrijk)

De logische contentmaat is de bestaande tegelmaat. **Het frame is groter dan de tegel** vanwege de transparante buitenmarge en glow. Nooit het volledige frame in dezelfde W×H Box persen. Dan wordt de rand te klein en ontstaat een ongewenste zwarte ruimte.

Voor een 480×270 asset die op een 240×135 dp tegel wordt getoond, is de uniforme factor 0.5 dp/bronpixel. Content is 240×135 dp; frame 264×159 dp; de marge is 12 dp aan elke kant. Beide delen hebben hetzelfde middelpunt. Hoekradius = 9 dp. Bij andere maten: factor = werkelijke tegelbreedte / contentbreedte. Hoogte moet dezelfde factor gebruiken. Gebruik de ratio die overeenkomt met de daadwerkelijke tegel. Indien ratio afwijkt, regenereer SVG/PNG op de werkelijke verhouding of gebruik een eigen codegetekend kader met passende radius en vaste decoratieve hoeken. Niet blind non-uniform rekken, croppen of via ContentScale.Crop de transparante rand afsnijden. De 5 geleverde ratio's zijn startformaten, geen verplichting om bestaande tegels van maat te laten veranderen.

Laagvolgorde van achter naar voor:
1. bestaande appachtergrond;
2. echte poster/tegelafbeelding en/of donkere container, clip uitsluitend content op dezelfde hoekradius;
3. bestaande scrim, badges, tekst en kijkvoortgang binnen de tegel;
4. transparant frame (boven de content, geen eigen focus/klik/semantiek);
5. eventueel noodzakelijke statusbadges die bewust buiten de content liggen, zolang ze de focusrand niet maskeren.

De root die beide lagen bevat is niet geclipt. Focus scaling op het gezamenlijke root-element, niet alleen op het frame of alleen op de foto. Laat de huidige LazyRow/parent voldoende ruimte voor glow en vergroting. Houd de gefocuste tegel boven de buren (`zIndex`) binnen de relevante container. Geen onnodige globale z-order veranderingen; controleer de eerste/laatste tegel en schermranden. Zorg voor bestaande remote hit area en correcte focus bounds op de logische content, niet de grotere PNG. Bij een zeer dichte grid: verminder schaal of gebruik compact codeframe i.p.v. layout te veranderen. Gebruik geen extra drop shadow als die de glow vertroebelt.

### Compose integratierichting

Onderstaand is een illustratieve layoutkern; pas aan aan de bestaande Compose TV-versie, huidige focus/modifier-keten en dimensies. De resource-map en click/focus handlers komen uit het project. Niet claimen dat dit reeds in de repo compileert.

```kotlin
// Voorbeeld: wDp/hDp zijn Dp, sourceW/sourceH zijn de logische assetmaten.
val factor = wDp.value / sourceW.toFloat()
val paddingDp = (24f * factor).dp
val radiusDp = (sourceRadius * factor).dp
val frameW = wDp + paddingDp * 2
val frameH = hDp + paddingDp * 2
val state = frameState(enabled, active, isFocused)
val frameId = frameResources.getValue(Triple(style, ratio, state))
// Plaats animatie/focus/click/semantiek op de bestaande root; geen clip daar.
Box(
    modifier = Modifier.size(wDp, hDp)
        .zIndex(if (isFocused) 1f else 0f)
        .graphicsLayer { scaleX = focusScale; scaleY = focusScale; clip = false },
    contentAlignment = Alignment.Center
) {
    Box(Modifier.matchParentSize().clip(RoundedCornerShape(radiusDp))) {
        ExistingTileContent() // huidige image, scrim, tekst, badges, progress
        if (!enabled) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.5f)))
    }
    Image(
        painter = painterResource(frameId),
        contentDescription = null,
        modifier = Modifier.requiredSize(frameW, frameH).align(Alignment.Center),
        contentScale = ContentScale.FillBounds
    )
}
```

`FillBounds` is alleen correct omdat frameW/frameH uit de canvasmaat met één uniforme factor volgen. `requiredSize` kan buiten de layoutbounds tekenen; verifieer op de echte LazyRow/Grid en reserveer waar nodig bestaande contentPadding/spacedBy. Houd overlays passief, niet clickable/focusable. In TV Material componenten die clip/focus styling intern toepassen: zet het frame in een niet-geclipte wrapper boven de bestaande kaart, maar laat de bestaande kaart het echte focusdoel blijven. Voorkom dubbele scaling. Gebruik bestaande Compose API's; geen upgrade afdwingen.

## 5. Performance en testen

- Gebruik voor kleine tegels passende decoded afmetingen, cache de painters/bitmaps en vermijd per-frame SVG rendering, blur, bitmapbewerking of resource lookup. Gebruik PNG met voorgedrukte gloed. Alleen alpha/scale kan kort geanimeerd worden. Niet alle 75 assets tegelijk preloaden; alleen gebruikte varianten/staten. Gebruik bestaande resource-/image-cache.
- Behoud de bestaande schermen, data, streaming, caching, providerlimiet (geen dubbele streams), versie/package ID en andere thema's. Geen functionaliteit wijzigen voor een kader. Geen nieuwe video of netwerkrequest bij focus. Bewaar bestaande startperformance.
- Test: 1080p en bestaande andere TV-resoluties; ten minste één tragere TV-box; horizontale rijen, posters, vierkant, 960:420 wide en 600:640 utility waar daadwerkelijk gebruikt. Focus snel van links naar rechts; geen verspringende layout, geen afgeknipte rand, geen flicker. Test scroll, back en focus restoration.
- Test tegelijkertijd actieve lamp aan en andere tegel focus; vervolgens focus op actieve lamp; dan uit/disabled. Alleen één focusglow, status blijft zichtbaar op ongefocuste actieve kaart. Geen ongewenste aan/uit-acties bij navigatie. Controleer voortgangsbalken afzonderlijk van de actieve ruitmarkering. Controleer leesbaarheid vanaf de bank en voorkom dat ornamenten inhoud afdekken.
- Vergelijk screenshots met `previews/tile_states.png` (zelfde content, verschillende states) en `previews/tile_formats.png`. Referentieborden zijn sfeer en geen exacte runtime UI. Controleer randen ook op de bestaande thuisachtergrond met decoratieve hoeken.
- Maak wijziging op afzonderlijke branch/commit, lokale debugbuild en testresultaten. Rapporteer concrete fouten/afwijkingen. Geen release publiceren of andere thema's wijzigen zonder toestemming.

## 6. Leveringsstatus

PNG en SVG zijn lokaal aangemaakt, de PNG-bestanden zijn RGBA en gecontroleerd op canvasmaat en transparant midden/buitenhoeken. De previews zijn uit de daadwerkelijke PNG-lagen opgebouwd. De metallic materialen zijn gestileerde, schaalbare interpretaties, geen letterlijke fotorealistische kopieën van het AI-concept. Dit pakket bevat geen geïmplementeerde APK, geen gevalideerde projectcode en geen runtime test op Android TV. Integratie en visuele acceptatie op het apparaat zijn onderdeel van de Claude-opdracht.
