# Hamon — Silver Edge / Notare

## Assets
- `menu_balk.png`: 1920 × 220, RGBA (8 bits per kanaal). Laat over de volledige breedte tekenen; in 1080p circa 200 px hoog. Laat de laatste 55 bronpixels uitfaden. De laatste rij is volledig transparant.
- `thuis_achtergrond.png`: 1920 × 1080, RGB. Donkere reflectie van het staal aan de onderzijde; de bovenste 200 px zijn vrijwel #0B0B0F.
- `preview.png`: combinatie zonder UI.
- `animatie/`: losse PNG- en SVG-lagen. `logo_letters`, `notare_lijn` en `hamon_woordmerk` hebben allemaal hetzelfde canvas (1600 × 500), zodat ze exact over elkaar passen. De SVG-letters zijn als paden getekend; geen font nodig. De reflectie is een afzonderlijke transparante PNG (512 × 180), de gereed-indicator is 256 × 256.
- `storyboard.png` en `storyboard/01.png` t/m `06.png`: conceptbeelden (geen video).

## Jetpack Compose — timings en gedrag
Gebruik een enkele state-machine met Intro, Loading, Ready en Exit. Geen kunstmatige voortgang of vaste wachttijd. Gebruik echte app-ready status. Als de data eerder klaar zijn, versnel of sla de resterende intro/loop over.

1. Ontwaken, 600 ms: Notare-lijn alpha 0 naar 0,18, FastOutSlowInEasing; achtergrond zwart (#0B0B0F) of de Thuis-achtergrond op 15% dekking.
2. Notare, 700 ms: lijn alpha 0,18 naar 0,9; een zachte reflectie verschijnt. Geen vervorming van de lijn.
3. Woordmerk, 450 ms: letters alpha 0 naar 1, FastOutSlowInEasing.
4. Laden, 3600 ms per loop: letters statisch, lijn alpha circa 0,75–1. Reflectie beweegt van links naar rechts langs de curve. Laat reflectie in de eerste en laatste 450 ms in-/uitfaden zodat de loop naadloos herstart. Gebruik een lineaire x-positie en een zachte alpha-easing; geen harde flitsen. Clip de reflectie indien gewenst tot de lijn met een vooraf gecachte mask. Herhaal alleen zolang nodig. Op 1920 × 1080: logo-canvas ongeveer 880 × 275 px, x=520, y=394; de reflectie is ongeveer 260–300 px breed. Schaal alle posities relatief aan het canvas.
5. Gereed, 950 ms: stop de herhaling op de huidige fase, laat de glans in ongeveer 200 ms zacht naar het midden bewegen, laat de play-indicator in 250 ms verschijnen en houd kort vast. Geen full-screen flits.
6. Exit, 550 ms: logo naar de echte bounds van het menulogo (gebruik dezelfde afbeelding voor splash en header, `ContentScale.Fit`). Fade tegelijk de play-indicator uit, de achtergrond naar volledige dekking en de menubalk naar 100%. De home-content mag kort na het begin van de overgang infaden. Gebruik FastOutSlowInEasing. Totale bevestiging en overgang circa 1,5 s.

## Performance
- Decodeer de PNG's één keer op de benodigde displayresolutie; cache painters/bitmaps. SVG's zijn bronbestanden; Android ondersteunt SVG niet rechtstreeks als drawable. Gebruik meegeleverde PNG's of converteer de paden naar VectorDrawable.
- Animeer alleen alpha, translationX/Y en scale via graphicsLayer. Geen realtime blur, geen video, geen frame-per-frame decode. De gloed is vooraf gerenderd.
- Gebruik een vaste layout voor logo en menu, geen animatie van de grootte van de UI-layout zelf. De artworklaag blijft statisch.
- Respecteer de systeeminstelling voor verminderde animatie: gebruik dan een stilstaand logo en korte crossfade.
- Test leesbaarheid, timing, beeldkwaliteit en vloeiendheid op de daadwerkelijke Android TV-hardware. De bestanden en storyboard zijn een ontwerpvoorstel, geen geteste Compose-implementatie.


## Uitbreiding: complete huisstijl en navigatie
- `merk/hamon_woordmerk.png` (1600 × 500, RGBA) en SVG: wit woordmerk met blauwe Notare-lijn. Gebruik `ContentScale.Fit`; broncanvas bevat padding. Controleer optische letterhoogte op TV.
- `merk/app_icoon.png` (512 × 512) en SVG: bron voor launcher-icon; behoud veilige marge bij ronde/adaptive maskers. `merk/tv_banner_1280x720.png` is de master, `merk/tv_banner_320x180.png` de launcher-resource. Gebruik de juiste Android manifest-verwijzingen, bijvoorbeeld android:banner en android:icon; behoud package-id en signing.
- `menu/`: acht items, elk `*_selected.png` en `*_unselected.png` plus SVG-bron. Thuis, Live, Gids, Films, Series: 348 × 128 px, render 174 × 64 referentiepixels. Zoeken, Instellingen, Afsluiten: 144 × 128 px, render 72 × 64. Alle PNG's RGBA; per paar identieke afmetingen. De labels en iconen staan reeds in de artwork; voeg geen dubbele tekst toe. `selected` betekent visuele D-pad-focus, niet automatisch de actieve pagina.
- `menu/manifest.json`: voorgestelde posities in 1920 × 1080 referentiecanvas; niet absolute dp-waarden. Schaal met de beschikbare breedte en pas aan aan veilige marges. Achtergrond naar 1920 × 200 referentiepixels; thuis-achtergrond full-screen. Logo en klok apart renderen. Klok live uit systeemtijd; voorbeeldpositie x=1550, y=119 (centrum); test leesbaarheid op de kromming. De klok is niet ingebakken.
- `previews/menu_states.png`, `menu_detail.png`, `menu_in_context.png`: visuele controle, niet als runtime-assets gebruiken.

## Opdracht voor Claude
1. Inspecteer eerst de bestaande Compose-navigatie, splash, thema, launcher-resources en huidige schermlayout. Behoud streaminglogica, providerlimiet, caching, gids, instellingen, huidige routes en bestaande functionaliteit. Wijzig geen app-ID, signing of versienummer zonder opdracht. Maak geen release zonder akkoord.
2. Kopieer alleen runtime-PNG's naar `res/drawable-nodpi/` (gebruik unieke Android-resource-namen, bijv. `hamon_menu_balk`, `hamon_thuis_selected`). Bewaar SVG's als ontwerpbron buiten resources; gebruik niet beide varianten als runtime-resource. Gebruik voor launcher het passende mipmap/drawable-beleid van het project. Pas zichtbare naam aan naar Hamon. Behoud bestaande iconen op andere schermen tenzij expliciet nodig.
3. Plaats de thuis-achtergrond achter content en het zwaardblad in een afzonderlijke statische headerlaag. Gebruik de manifestposities als startpunt. Bereken schaal vanuit de werkelijke viewport; clip niet de gloed. Houd tijd, logo en interactieve knoppen afzonderlijk. Houd de bestaande compacte Thuis-tegels.
4. Maak elk menu-item een echte focusbare/clickable Compose-node met vaste bounds. Gebruik `onFocusChanged` om de selected/unselected painter te kiezen. Zet `contentDescription`/semantics op de Nederlandse naam, ook voor de drie icon-only acties. D-pad links/rechts volgt manifestvolgorde; omlaag naar content; omhoog herstelt laatst gefocuste tab; OK activeert bestaande route of actie. Exit vraagt bevestiging indien de app dat al doet. Back behoudt bestaande gedrag. Geef de actieve route zonder focus een bescheiden extra indicator in code, bijvoorbeeld een dun blauw lijntje; gebruik geen tweede heldere focuscapsule. Laat focus niet verspringen door hercompositie. Geen extra schaalanimatie nodig; de artwork heeft al gloed. Desgewenst 120–160 ms crossfade zonder layoutwijziging.
5. Implementeer splash volgens bovenstaande state-machine. Gebruik echte app-ready status, niet een timer als vervanging. Laat de bestaande initialisatie parallel doorgaan. Cache alle bitmaps; reflectie beweegt, Notare blijft statisch. Respecteer lifecycle en annuleer animaties bij verlaten. Test bij zowel snelle als langzame initialisatie.
6. Test op 1080p en 4K (ook overscan/safe area), leesbaarheid bij avondgebruik, alle acht D-pad-focusovergangen, OK, terug, exit, actieve tab, launcherbanner, herstart en splash. Controleer dat geen dubbele streams of onnodige decodes ontstaan. Rapporteer wijzigingen en testresultaten voordat je een APK/release bouwt.

De assets zijn grafisch voorbereid en op afmetingen en alpha gecontroleerd. De Compose-integratie is niet uitgevoerd of op echte TV-hardware getest. De precieze layout en focuskoppeling moeten worden afgestemd op de bestaande codebase.
