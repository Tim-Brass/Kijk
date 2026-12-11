# NORIA — bouwbrief voor Claude

**Ontwerpstatus:** uitgewerkt concept + losse UI-assets, geen reeds geïmplementeerde of geteste Android TV-build.
**Doel:** voeg NORIA toe aan de bestaande Kijk/Hamon IPTV-app als complete, optionele visuele huisstijl. Gebruik de bestaande architectuur. De naam NORIA hoort bij deze huisstijl; verander package/applicationId, ondertekening, provider, gegevens en bestaande functionaliteit niet. Als het project al een themasysteem heeft, gebruik dat. Anders voeg een kleine theme-configuratie toe, zonder de bestaande Hamon/Kijk-varianten te verwijderen. Deze keuze maakt het concept omkeerbaar; niet stilzwijgend een bestaande installatie of release vervangen.

## 1. Creatieve richting

NORIA verwijst naar een historisch waterrad: beweging, mechaniek, nieuwsgierigheid en ontdekking. Inspiratie: de avonturenwereld van Jules Verne, Indiana Jones en Jumanji. Niet letterlijk een filmfranchise, en geen game-menu of pretpark. Het moet een premium, volwassen, rustige Android TV-app blijven voor het gezin: Live-tv, Gids, Films, Series, favorieten, sport, smart home. De avontuurlijke stijl is de omlijsting; echte content is de hoofdrol.

- Donker leer, oude cartografie, koper/antiek messing, subtiele goudkleurige gravures, diepe emeraldgroene accenten; warme amberreflecties bij focus.
- Logo NORIA in klassiek serif-kapitaal; de O is een compact mechanisch waterrad/kompas. De losse vectorversie in `assets/branding` is de implementatieversie; conceptborden tonen een rijker driedimensionaal logo, niet pixel-identiek aan deze vectorversie.
- Eventuele slogan: **The world turns, discovery begins.** Alleen op een branding- of over-scherm indien gewenst; niet op de compacte menubalk. Geen geforceerde tekst op laadscherm.
- Kaarten, expedities, instrumenten en jungle alleen subtiel aan de rand. Geen drukke illustraties achter tekst, geen felle goudvlakken, geen voortdurende glans op alle knoppen, geen extra geluiden.
- Voorbeeldfilms, zenders, tijden, posterbeelden en namen op conceptborden zijn uitsluitend illustraties. Niet in productie overnemen; gebruik echte providerdata en bestaande contentlogica.

### Palet

| Token | Hex | Rol |
|---|---|---|
| Obsidian | #100E0B | Basiskleur |
| Dark leather | #302318 | Paneel/knop |
| Antique brass | #BC914F | Actief item, fijne details |
| Amber gold | #E8BD70 | Actieve tekst, selectie-indicator |
| Focus edge | #FFE0A0 | Heldere rand van huidige D-pad-focus |
| Deep emerald | #203C35 | Accent, donkere diepte |
| Ivory | #F5E9D1 | Primaire tekst |
| Muted ivory | #C5B79C | Secundaire tekst |
| Disabled | #796E5E | Uitgeschakelde tekst en iconen |

Typografie: NORIA-logo is een vector met omgezette lettercontouren (geen fontinstallatie nodig). Titels van grotere hero's mogen een klassieke serif krijgen, mits leesbaar. Gebruik bestaande sans-serif voor functionele tekst (Android system sans/Roboto of reeds aanwezige Inter). Geen nieuw font downloaden zonder reden/licentiecontrole. Houd ondertiteling en kleine gidsgegevens functioneel en rustig. Geen fontbestanden in dit pakket.

## 2. Wat is leidend bij tegenstrijdige voorbeelden?

1. Deze README en echte losse assets in `assets/` zijn de bouwspecificatie.
2. `previews/menu_detail.png` en `previews/ui_states.png` zijn uit de daadwerkelijke assets opgebouwd en leidend voor menu- en focusgedrag.
3. Noria conceptborden `references/06_*` t/m `09_*` geven sfeer, kleuren en materiaalgevoel. De verticale zijbalk en game-achtige menu's zijn alternatieve visuele schetsen; **niet invoeren** in plaats van de bestaande horizontale bovenbalk. Tekst/percentages uit de borden zijn geen specificatie.
4. Explorer-illustraties `references/01_*` t/m `05_*` tonen hoe het concept oorspronkelijk ontstond. Alleen als inspiratie gebruiken; merknaam The Explorer vervangen door NORIA, geen teksten, screenshots, hero-artwork of decoratieve platen uit de beelden knippen.

## 3. Assetmapping en layout (1920×1080 ontwerpreferentie)

| Asset | Bestand onder assets/ | Formaat / rol |
|---|---|---|
| Thuis-achtergrond | backgrounds/thuis_achtergrond.png | 1920×1080 RGB, geen tekst; full-screen |
| Menubalk | backgrounds/menu_balk.png | 1920×220 RGBA; onderste 25% vervaagt naar alpha 0 |
| Woordmerk | branding/noria_wordmark.png / .svg | 1600×382 RGBA, transparant |
| Kompas/waterrad | branding/noria_symbol.png / .svg | 512×512 RGBA, transparant |
| Launcher-icoon | branding/noria_app_icon.png / .svg | 512×512, afgeronde donker-groene plaat |
| Android TV-banner | branding/noria_tv_banner_1280x720.png | 1280×720 bron |
| Android TV-banner klein | branding/noria_tv_banner_320x180.png | 320×180 output voor launcher indien passend bij bestaande manifestconfig |
| Knopplaten | ui/buttons/nav_*.png / .svg | 360×112 RGBA; brede labels |
| Icoonknopplaten | ui/buttons/square_*.png / .svg | 112×112 RGBA |
| Iconen | ui/icons/<naam>_<state>.png / .svg | 96×96 RGBA; zonder tekst |
| Switches | ui/toggles/toggle_<on/off>_<normal/focused>.png / .svg | 140×80 RGBA |
| Tegelframes | ui/cards/{landscape,poster}_{normal,focused}.png / .svg | 480×270 of 320×480 RGBA |
| Laadscherm | loading/loading_background.png | 1920×1080 RGB |
| Statisch eindbeeld | loading/loading_final_frame.png | 1920×1080 RGB |
| Laadlagen | loading/wordmark_{letters,ring,rotor}.png / .svg | gelijke 1600×382 canvassen |
| Los kompas | loading/compass_{ring,rotor}.png / .svg | 400×400 RGBA; alternatief voor losse badge |
| Timing/pivot | loading/animation_spec.json | timings + genormaliseerd rotatiepunt |

Maak alle bestanden in Android-resources lowercase met underscores (reeds gedaan). PNG is directe runtime fallback; gebruik vector alleen als de conversie naar Android VectorDrawable correct is getest. SVG met gradients kan niet altijd direct als VectorDrawable worden gebruikt. Gebruik geen SVG-parser per recompositie; PNG's uit drawable-nodpi zijn een veilige start. Geen conceptborden in de APK. Hergebruik assetlagen in plaats van per label opnieuw samengestelde textures.

### Menubalk

- Full-width overlay boven content; behoud de bestaande topnavigatie en alle huidige bestemmingen: logo links, Thuis, Live, Gids, Films, Series, vergrootglas, tandwiel, exit (deur), klok rechts. Eventuele overige bestaande tabs/functies behouden. Geen nieuwe fictieve tab Collecties of game-labels toevoegen.
- Gebruik voor positie/spacing `previews/menu_detail.png`. Referentie: logo x=56..316, menuknoppen ongeveer 345..1419, kleine iconen x≈1430..1695, klok rechts met 50 px marge. Referentie is geen absolute dp-layout. Houd bestaande responsive layout en focus-safe margins aan (circa 48–56 px op 1080p). Fit logo en knopplaten binnen beschikbare ruimte zonder overlap; geen stretch van woordmerk of icoon. De menubalk zelf mag naar ca. 200 px hoogte worden geschaald. Zet menucontrols boven de texture als afzonderlijke UI.
- Tekstzone rond y=90–170 px; witte/ivory tekst op donker. De klok is dynamische bestaande klok (geen gebakken voorbeeldtijd). Logo ongeveer 36 px hoog op daadwerkelijke menuweergave, met voldoende padding en behoud aspect ratio.
- Gebruik gewone labels uit strings/resources (Nederlands), geen tekst in knopplaten. Tekst kan daardoor worden vertaald, toegankelijk voor TalkBack en schaalbaar.
- Breedte tekstknoppen afhankelijk van beschikbare ruimte. In de PNG-platen zit padding voor de focusgloed. Bij afwijkende aspect ratio liever 9-slice of een Compose-vorm met dezelfde kleuren/randen gebruiken dan afgeronde randen uitrekken. Voor iconen nooit een brede plaat vervormen: gebruik square_*.
- Focusgloed mag nergens door clipping van een ouder Row/Box verdwijnen. Houd hit-area en focusafstanden constant; geen relayout bij focus. Iconen referentie 32–36 px, navigatietekst ca. 28 px bij 1080p, aanpassen op werkelijke TV-density. Labels en iconen samen centreren. Gebruik contentDescription voor zoeken, instellingen, afsluiten. De klok is niet focusbaar tenzij bestaande functionaliteit dat vereist.

## 4. Cruciaal: actief ≠ D-pad-focus ≠ ingedrukt

Het laatste user-voorbeeld vraagt expliciet hoe een knop eruitziet als hij AAN/actief is terwijl een andere knop geselecteerd is. Dit is geen optioneel detail. Houd twee onafhankelijke states bij: `activePage` (huidige route) en `hasFocus` (D-pad). Bij switches is `checked` het onafhankelijke tweede gegeven. D-pad-verplaatsing mag niet automatisch de actieve route wijzigen. OK/Enter commit de navigatie of toggle; focus alleen geeft visuele feedback.

| Actief? | Focus? | Asset | Icon state | Visueel |
|---|---|---|---|---|
| nee | nee | nav_inactive | normal | donker, rustige messingrand |
| ja | nee | nav_active | active | warm messing, goudkleurig icoon/tekst, korte onderlijn, GEEN sterke glow |
| nee | ja | nav_focused | focused | heldere goudrand met beperkte halo, ivory tekst; nog niet geopend |
| ja | ja | nav_active_focused | focused | warmer gevuld, heldere rand én onderlijn |
| disabled | n.v.t. | nav_disabled | disabled | gedimd, geen actie |
| pressed | ja | nav_pressed | focused | korte feedback, terug naar juiste onderliggende state |

De onderlijn markeert de huidige bestemming zelfs als de focus op een ander item staat. Focusrand is gereserveerd voor de huidige interactie. Voorbeeld: Thuis actief, Films focus → Thuis = nav_active; Films = nav_focused. Druk OK → Films wordt actief + focus. D-pad naar Gids → Films blijft nav_active, Gids krijgt nav_focused. Bij focus buiten het menu blijft de actieve tab zichtbaar.

Voor icon-only acties dezelfde mapping met square_*. Zoek-, settings- of exit-knop hoeven alleen actief te zijn als hun bestaande route dat werkelijk is. Exit behoudt bestaande bevestiging indien aanwezig; geen onverwachte exit bij focus. Pressed is tijdelijk (circa 80–120 ms, optioneel) en mag geen extra navigatie of streamstart veroorzaken.

Pseudocode (pas aan aan bestaande API's):

```kotlin
enum class NoriaState { INACTIVE, ACTIVE, FOCUSED, ACTIVE_FOCUSED, DISABLED, PRESSED }
fun noriaState(enabled: Boolean, active: Boolean, focused: Boolean, pressed: Boolean): NoriaState = when {
    !enabled -> NoriaState.DISABLED
    pressed && focused -> NoriaState.PRESSED
    active && focused -> NoriaState.ACTIVE_FOCUSED
    focused -> NoriaState.FOCUSED
    active -> NoriaState.ACTIVE
    else -> NoriaState.INACTIVE
}
// active = currentRoute == item.route; focused = onFocusChanged/isFocused
// OnClick / OK -> existing navigation callback only. Never navigate in onFocusChanged.
```

Gebruik de bestaande focusable/clickable/TV Material-component. Voorkom dubbel focusbaar maken of dubbel onClick door custom key handlers. Laat Back en D-pad focus restoration op dezelfde manier werken als nu. Houd rekening met een eventuele bestaande focus-preview van programma-info; behoud die, maar start geen video alleen door focus.

### Switches / actieknoppen / tegels

- `toggle_off_normal`, `toggle_on_normal`, `toggle_off_focused`, `toggle_on_focused`: echte checked-state (links grijs / rechts goud) blijft zichtbaar als de focus op een andere instelling staat. Focus kan desgewenst om de gehele rij worden getekend in plaats van rond de schakelaar; gebruik één duidelijke focusrand, niet dubbel. Disabled via bestaande semantiek en gedimde tint.
- Actieknoppen (Afspelen, Terug, Details): normale vs focused plaat; actief alleen bij echte persistente toestand zoals favoriet, geen actieve route aanduiden op een gewone eenmalige actie. Gebruik native tekst. `play_*`, `favoriet_*` iconen aanwezig.
- Tegels: overlay `landscape_normal` of `poster_normal`; focus = goudrand, eventueel scale 1.025–1.04 binnen bestaande performancebudget. Behoud scrollpositie, geen layout shift. Zet de focusrand boven de afbeelding en donkere tekstoverlay; clips moeten de rand niet afsnijden. De kaartafbeelding blijft actuele content; geen AI-gegenereerde filmposters als productiecontent.

## 5. Schermen

**Thuis:** behoud bestaande welkomstbalk (foto/uitgelicht), favoriete zenders, sport (F1/voetbal/gezinsdata indien bestaande), smart home en films/series. Achtergrond full-screen en decoratie aan randen. Zachte goudkleurige focusrand, horizontale rijen en huidige tegelformaten. Content-artwork niet recoloren. Geen gebruikersnaam toevoegen als die niet al gewenst was; geen extra carrousel afdwingen. Behoud bestaande click op kaart en contextmenu.

**Live:** behoud bestaande zenderlijst, speler, programmadetails, OK-menu en bestaande logica. Goud/brons voor focus en progress; geen nieuwe stream of player door het thema. Donkere panelen waar tekst over video staat. Gebruik huidige informatiehiërarchie, niet de fictieve zenders uit referentie 03/09.

**Gids:** behoud compacte EPG-cellen, tijdlijn, zenderlogo's, sterren en scroll. Subtiele messinglijn voor actuele tijd, lichte goudrand voor D-pad-focus; actieve/nu lopende uitzending met gedimde ambermarkering, niet een tweede heldere focus. Geen kaarttexture achter individuele EPG-cellen. Gebruik uniforme, snel renderbare oppervlakken. Geen extra netwerkverzoeken voor achtergrond.

**Films/Series:** bestaande grids/posters, detailpagina, filters en afspelen. Donkere canvas, zachte goudrand, eventueel klassiek serif voor grote koppen. Poster-aspect ratio en bestaande metadata behouden. Hero-afbeelding is echte content. Geen avonturenfilm-voorselectie of fictieve collectie hardcoderen.

**Zoeken / instellingen / exit:** zelfde thematokens en iconen. Behoud toetsenbord, query, filters, toggles, instellingenpersist en back/exit-dialogen. De app is geen nieuw spel, dus geen gewijzigde menuhiërarchie. Eventuele bestaande fout-, lege- en offline-schermen dezelfde kleuren geven met duidelijk leesbare status.

De gids, films, series en instellingen krijgen voorlopig hetzelfde donkere basiscanvas of een eenvoudiger effen paneel; geen eigen zware fotobestanden nodig. Dit is bewust gekozen om performance en leesbaarheid te bewaren.

## 6. Laadanimatie — The world turns

Dit pakket bevat geen MP4 en geen werkende Compose-module. De code-animatie is bewust gekozen: continue, lichtgewicht, onbeperkt herhaalbaar, zonder videodecoder of streamingconnectie. Zie `previews/loading_storyboard.png` en `assets/loading/animation_spec.json`. Conceptbeeld `references/06_noria_loading.png` toont een fotorealistisch waterrad en voortgangsbalk, maar geen fictief percentage overnemen.

**Beweging:** donkere kaartachtergrond en centraal NORIA-woordmerk. De letters en buitenring zijn statisch; alleen het binnenste rad van de O beweegt rustig. Een kleine warme glans is optioneel, getekend in Compose via alpha, niet via een continu blur-effect. Voor een exacte uitlijning zijn `wordmark_letters`, `wordmark_ring` en `wordmark_rotor` identieke canvassen. Leg ze op dezelfde bounds met ContentScale.Fit en identieke alignment. Rotatie uitsluitend op rotor, rond de in JSON opgegeven pivot (`x≈0.33955`, `y≈0.49565` van het 1600×382 canvas). Gebruik `graphicsLayer { transformOrigin = TransformOrigin(x, y); rotationZ = angle }`. Let op: pivot moet slaan op de werkelijk getekende rechthoek, niet op een grotere letterbox. Alternatief: afzonderlijke `compass_rotor` en ring in vierkant met pivot in het midden; niet tegelijk met de O gebruiken.

| Fase | Duur | Gedrag |
|---|---:|---|
| Start | 0–900 ms | achtergrond direct aanwezig, kompas en letters zacht opkomen |
| Loading | 6400 ms / omwenteling | gelijkmatige rustige rotatie, naadloos herhalen zolang initialisatie loopt |
| Ready | circa 900 ms | rem rustig af naar eerstvolgende equivalente ruststand (veelvoud van 360°, niet terugschieten), subtiele glans, daarna statisch logo |
| Transition | 350 ms | logo van midden naar bestaande menuplaats, achtergrond naar Thuis; alternatief eenvoudige zachte crossfade zonder dubbele logo's |

Geen percentages tenzij bestaande initialisatie werkelijk kwantificeerbaar is. Bij trage start na circa 30 s toon een rustige status of bestaande fout/herstelactie; geen oneindige blokkade als er een fout is. Gebruik bestaande readiness/error events. Bij cold start loopt de intro parallel met de normale initialisatie. Als app al gereed is, rond intro snel af en voeg geen minimum-wachttijd van 6–8 s toe. Als app na 5, 15 of 30 s pas gereed is, loop de rotor door tot readiness en stop netjes. Bij warm resume geen intro opnieuw. Bij disabled/reduced motion, decoder/resource-probleem of animatie-fout: gebruik `loading_final_frame.png` of donkere achtergrond met statisch woordmerk en normale status.

**Compose uitvoering (richting, geen compile-gevalideerde code):** een state machine Intro -> Loading -> Ready -> Home (plus Error), met een Animatable voor rotationZ en alpha, gecanceld wanneer lifecycle/splash eindigt. Start init slechts één keer via bestaande ViewModel/repository. Bij ready eerst lopende rotatie stoppen op huidige hoek, dan korte ease-out naar ruststand en homeTransition; `navigate` exact één keer via bestaande gate. Gebruik `remember` voor painter/resources, lifecycle-aware collectie van state en een lokale animation coroutine. Voorkom dat animatie rotaties de hele app hercomponeren. Zet de statische eindframe-afbeelding pas neer als de ruststand overeenkomt met de compositie. Geen video of netwerkresource nodig. Als een latere optionele filmintro wordt toegevoegd, speel die lokaal één keer, geen audio, houd het geëxtraheerde laatste frame vast, release player, overgang alleen bij readiness; niet nu bouwen zonder nieuwe opdracht.

## 7. Bouwvolgorde en performance

1. Inspecteer bestaande repo, laatste stabiele branch/versie en huidige theme-, nav-, focus-, player-, laad- en resource-implementatie. Maak een aparte branch of commitgrens voor Noria. Benoem geraakt bestand per module. Geen nieuwe app vanaf nul.
2. Voeg de NORIA-tokens en assets toe. Gebruik bestaande schermen; configureer het thema met fallback naar huidige assets. Bouw de bovenbalk met alle states. Hergebruik huidige routes/actions.
3. Pas Thuis, Live, Gids, Films, Series, zoek- en settings-styling toe; geen functionele regressies. Voeg de laad-state machine toe op de bestaande readiness gate. Behoud app-start, terugkeren en foutafhandeling.
4. Houd performance: decode 1920×1080 afbeeldingen één keer, geen per-frame blur/render van bitmaps; geen nieuwe grote dependencies; re-use painter en keys in LazyRows/Lazy grids; geen dubbel focus-event, geen stream bij focus. Geen dubbele IPTV-player of tweede netwerkstream, geen wijzigingen aan caching, WMS of niet-relevante modules. Gebruik passende resource variants/density. Test op echte tragere Android TV-box.
5. Bouw lokaal (bestaande debug/build-taak, bijvoorbeeld `./gradlew assembleDebug` als dit in repo klopt), run bestaande tests/lint en voeg gerichte state/route-tests toe. Maak een wijzigingssamenvatting en screenshots van actieve + focused state, gids, thuis en loading. Als build faalt: exacte fout en getroffen bestanden melden, niet als voltooid presenteren. Publiceer of deploy geen release zonder expliciete opdracht. Behoud package ID/signing/data compatibiliteit.

## 8. Acceptatiecriteria

- [ ] NORIA zichtbaar als gekozen theme/naam; oude themes blijven intact indien aanwezig. Geen The Explorer/placeholder tekst in nieuwe runtime UI.
- [ ] Thuis actief + Films focus: twee duidelijk verschillende toestanden zoals preview; D-pad links/rechts verandert focus, niet route. OK commit eenmalig. Focus buiten menu: actieve tab zichtbaar.
- [ ] De vier togglecombinaties zijn visueel en semantisch correct; focus verandert checked niet. Disabled niet uitvoerbaar. Focus restoration, Back, zoeken, exit en klok werken.
- [ ] 1080p en andere bestaande TV-resoluties: geen afgesneden logo/rand, geen overlappende menu-items, leesbare witte/ivory tekst en geen clipping van gloed. Controleer met echte remote.
- [ ] Live/Gids/Films/Series behouden inhoud, caching, scroll, player en alle huidige functionaliteit; geen extra verbinding/stream. Geen nepcontent in release.
- [ ] Cold start met ready vóór intro-einde, na 5/15/30 s; warm resume; error/offline; stop/cancel correct, geen dubbel navigeren, geen zwart tussenframe. Meet starttijd en vergelijking met huidige versie. Geen laadduur kunstmatig oprekken.
- [ ] Test werkelijke TV-device performance; noteer build/testresultaten. Alleen als gebruiker expliciet vraagt: release bouwen/publiceren.

## 9. Pakketstructuur en beperkingen

`references/` bevat alle relevante eerder getoonde Noria/Explorer-ontwerpschetsen, inclusief nieuwe overkoepelende conceptplaat en schone bronachtergrond. `assets/` bevat bruikbare PNG en SVG-lagen. `previews/` bevat uit assets opgebouwde state-voorbeelden en een storyboard. `ASSET_MANIFEST.json` vermeldt de relatieve paden, afmetingen en modi van alle afbeeldingen. `OPDRACHT_VOOR_CLAUDE.md` is de korte startopdracht.

Niet inbegrepen: bestaande Android projectcode, echte providerdata, rechten op fictieve filmposters, een gerenderde laadvideo, of aparte fotoachtergronden voor elk scherm. De app is hier niet gecompileerd of op hardware getest. De mockups zijn illustratief; het daadwerkelijk geïmplementeerde resultaat moet door Claude op de bestaande repo worden geverifieerd. Merkbeschikbaarheid NORIA is niet onderzocht.
