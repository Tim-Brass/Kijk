# HIRU — Silver Edge | branding update

**Naam:** HIRU (woordmerk in gestileerde kleine letters: `hiru`).
**Slogan:** FORGED TO FLY.
**Beeldmerk:** gekozen zilveren zwaluw in zijaanzicht, naar rechts vliegend, gevorkte staart, blauw onderste vleugelaccent. Geen grote H achter de vogel: de gebruiker koos expliciet de horizontale variant uit `reference/gekozen_ontwerp.webp`.

## Scope
Dit pakket vervangt de merkidentiteit van Hamon, niet de bestaande app-architectuur of Silver Edge UI. Behoud menu-/zwaardblad, Notare-lijn, achtergrond, focusgedrag, tegelindeling, sportlogica, weergave van Homey en alle andere functionaliteit. Verwijder NORIA niet automatisch uit de codebase, maar bied deze niet aan als actieve huisstijl als de gebruiker die al heeft uitgeschakeld. Houd bestaande instellingen en opgeslagen thema-IDs compatibel. De huidige codebase is de bron van waarheid voor layout, data en bestaande interacties.

## Assets en toepassing
| Bestand (onder branding/) | Gebruik |
|---|---|
| `hiru_logo_horizontal.png` | Primair logo, transparant; menubalk en overige compacte horizontale toepassingen |
| `hiru_logo_with_tagline.png` | Groot merkbeeld met slogan; splash/promotie |
| `hiru_symbol.png` | Los beeldmerk, transparant; compacte toepassingen, animatie |
| `hiru_wordmark.png` | Los woordmerk; alternatief als de header echt te weinig ruimte heeft |
| `hiru_tagline.png` | Losse slogan, transparant |
| `*_flat_light.svg` / `.png` | Eenvoudige witte silhouetvariant, op donkere ondergrond |
| `*_flat_dark.svg` / `.png` | Donkere silhouetvariant, op lichte ondergrond |

Metallic PNG's zijn uit het originele AI-brandboard vrijgemaakt en hebben transparante achtergrond. Dit bewaart de originele metallic textuur beter dan het opnieuw tekenen van het logo. De vlakke SVG's zijn vereenvoudigde contourtraceringen, geen metallic vector-reconstructies. Niet gebruiken om de metallic master te overschrijven. Niet automatisch tinten met `ColorFilter` op de metallic versies. Behoud de verhouding; nooit uitrekken.

### Android TV launcher
- `launcher/hiru_tv_banner_320x180.png` is de TV-launcherbanner op de gebruikelijke 320×180-resolutie; de 640×360 en 1280×720 zijn grotere bronnen. Gebruik het juiste density/resourcebeleid van het bestaande project; kopieer niet alle resoluties naar dezelfde resource directory. De naam is al zichtbaar in de banner; geen slogan of tweede tekst toevoegen.
- `launcher/hiru_icon_1024.png` is de vierkante master; 512, 192, 96 en 48 px zijn afgeleiden. Gebruik passend mipmap/density-beleid; voor kleine iconen bij voorkeur de losse zwaluw zonder tekst als dat beter leesbaar is.
- `hiru_adaptive_foreground_432.png` en `hiru_adaptive_background_432.png` vormen de twee afzonderlijke adaptive icon-lagen. De foreground bevat alleen de zwaluw, met veilige marge. Test de werkelijke launcher-maskers; gebruik Android adaptive-icon XML indien het project dat ondersteunt.
- Wijzig `android:label`, relevante gelokaliseerde app_name strings, `android:banner`, icon/roundIcon verwijzingen waar passend. Controleer Leanback launcher activity, ook eventuele eigen label/banner overrides. Wijzig package-ID, applicationId, signing key en dataopslag NIET. Geen store-publicatie of release zonder akkoord.

### Menubalk / Compose
- Render het primaire horizontale logo als afzonderlijke niet-focusbare `Image` met `ContentScale.Fit`; toegankelijkheidslabel HIRU als passend, geen dubbele tekst. Bestaande logo-slotbreedte en menu-item posities behouden; optisch centreren en op TV controleren. Als het woordmerk op afstand te klein blijkt, kies het losse woordmerk in de header en gebruik de zwaluw elders; geen horizontale vervorming.
- Laat de bestaande Silver Edge headerachtergrond en zwaard/Notare-details intact. Vervang alleen ingebakken Hamon-tekst waar werkelijk aanwezig (gebruik de bestaande logo-vrije achtergrond, niet een overschildering van het volledige menu).
- Houd actieve pagina en D-pad-focus gescheiden. Geen layoutverschuiving of extra focusstop door het logo.

### Splash en animatie
`splash/hiru_splash_1920x1080.png` en `hiru_splash_3840x2160.png` zijn statische voorbeelden. Voor runtime-animatie: `hiru_splash_background.png` met de drie geregistreerde transparante lagen `symbol_layer.png`, `wordmark_layer.png` en `logo_layer.png`. Alle drie hebben hetzelfde canvas en exacte relatieve positie. Gebruik ofwel het complete logo, ofwel symbol + wordmark, nooit beide tegelijk.

Optioneel HIRU-intro: symbol laag alpha 0→1 en translationX van -4% van de logobreedte naar 0 in circa 450 ms, woordmerk fade-in circa 250 ms, daarna alleen rustige bestaande loading-indicator zolang de echte initialisatie niet gereed is. De lagen bewegen als geheel, geen vogelvleugels animeren en geen video. Gebruik dezelfde logo-afbeelding en verhouding bij de overgang naar de menubalk. Respecteer reduce motion (statisch logo/korte crossfade). Als het bestaande zwaard-intro behouden blijft, vervang uitsluitend de eindlogo-lagen en oude tekst door HIRU; voorkom dubbele intro's. Bij snelle startup intro overslaan of versnellen. Geen fictieve percentages, geen vaste minimumwachttijd. Gebruik echte ready state, cache bitmaps en stop animaties bij lifecycle exit.

### Kleuren
Obsidian `#08090C`, Graphite `#191C22`, Titanium `#38424F`, Silver `#C0CDD8`, accent `#3D7BFF`, tekst `#F5F5F7`. Dit zijn ontwerpwaarden; behoud de bestaande geteste kleurentokens als ze al overeenkomen. Slogan alleen bij groot merkbeeld; geen Japanse elementen toevoegen.

### Testen / oplevering
1. Inventariseer alle zichtbare Hamon/Kijk-naamreferenties en bepaal welke daadwerkelijk branding zijn. Geen globale search/replace op interne IDs, URLs, routes of technische logs.
2. Test cold start, warm start, trage provider, launcher banner/icon, terugkeer naar home, 1080p en 4K. Controleer leesbaarheid op kijkafstand en overscan/safe area.
3. Test alle bestaande routes, D-pad focus, live tv, gids en streamlimiet; controleer dat sportkaarten conditioneel blijven verschijnen (F1, Eredivisie, Champions League, Nederlands elftal, EMK etc.).
4. Rapporteer wijzigingen en lokale build/testresultaten. Geen versie-bump, commit/push of release zonder toestemming.

De branding-assets zijn voorbereid en op bestandstype, afmetingen en alpha gecontroleerd; geen APK gebouwd of runtime-integratie getest. PNG's op grote canvasformaten zijn opschalingen/composities van de oorspronkelijke artwork, geen nieuwe native 4K-logo-master. De naam is niet op merkenrecht/beschikbaarheid onderzocht.
