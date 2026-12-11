# Hamon — The Forging | Android TV / Jetpack Compose

Dit pakket vervangt uitsluitend de eerdere splash/laadanimatie van de Hamon Silver Edge-huisstijl. De bestaande menubalk, achtergronden, navigatie, streaming- en cachinglogica blijven behouden. De video is een lokale, stille montage en heeft geen netwerk nodig.

## Bestanden

| Bestand | Gebruik |
|---|---|
| `hamon_forge_intro.mp4` | Lokale eenmalige intro; 1280×720, 30 fps, 240 frames, 8,0 s, H.264 Main, yuv420p, geen audio, ongeveer 1,9 MB. |
| `hamon_start_frame.png` | Eerste gedecodeerde videoframe; placeholder voordat het eerste frame is gerenderd. |
| `hamon_last_frame.png` | Laatste gedecodeerde videoframe; exacte visuele hold/fallback na afloop. |
| `hamon_end_clean.png` | Optionele eindachtergrond zonder woordmerk voor een losse logo-overgang. |
| `hamon_end_logo.png` | Optioneel transparant woordmerk; exacte bronpositie in manifest. |
| `manifest.json` | Afmetingen, logo-bounds en voorgestelde timings. |
| `storyboard_preview.png` | Zes referentiebeelden uit de MP4, niet gebruiken in runtime. |

Plaats de MP4 in `app/src/main/res/raw/hamon_forge_intro.mp4` en de PNG's die werkelijk worden gebruikt in `res/drawable-nodpi/`. Gebruik de bestaande Media3/ExoPlayer-versie van het project indien aanwezig, maar maak een **afzonderlijke lokale splash-player**. Gebruik hiervoor nooit de IPTV-player, een IPTV-URL of een providerstream. Voeg geen dependency toe als de bestaande stack dit al ondersteunt. Zet repeat mode uit, mute de player, schakel afspeelcontrols uit en start zodra de splash zichtbaar en het scherm actief is. Gebruik een lokale resource-URI, bijv. Media3 `RawResourceDataSource.buildRawResourceUri(R.raw.hamon_forge_intro)` of de equivalente resource-URI voor de gebruikte versie. Gebruik één player per splash en release deze na het wisselen naar een stilstaand beeld.

## Gewenst gedrag (leidend boven eerdere splash-instructies)

**Cold start:** speel de intro maximaal één keer volledig af terwijl de app parallel initialiseert. Dit is een bewuste keuze: de filmische intro is circa 8 s, dus bij een app die na 5 s gereed is kan circa 3 s extra wachttijd ontstaan. Geen extra timer na afloop; de 8 s zijn geen maatstaf voor gereedheid. Zodra video én app gereed zijn, volgt direct een crossfade van 350 ms. Als de video eerder klaar is, blijft het laatste beeld onbeperkt zichtbaar tot de echte initialisatie gereed is of de bestaande foutafhandeling overneemt. Geen herhaling van smeedslagen.

**Warm start / terugkeer uit achtergrond:** geen nieuwe video bij recompositie, focuswissel, terugkeer vanuit detailpagina, hervatten of zenderwisseling. Hergebruik het bestaande navigatiegedrag. Alleen bij een nieuwe echte koude initialisatie mag opnieuw een intro starten. Bij gereduceerde animatie of op verzoek van de gebruiker: sla de video over, toon direct het eindbeeld en wacht op app-ready. Optioneel later een instelling voor snelle start toevoegen, maar standaard niet zonder akkoord wijzigen.

| Gebeurtenis | Gedrag |
|---|---|
| Start | Start app-initialisatie en lokale video parallel; eerste frame als overlay totdat werkelijk beeld is gerenderd. |
| App ready vóór video-einde | Onthoud ready; speel film af tot einde; ga naar Home zodra het eindbeeld is geplaatst. |
| Video klaar vóór app ready | Toon laatste PNG op dezelfde positie en schaal; release player; wacht. |
| App ready na video-einde | Crossfade naar de bestaande Home-route; geen tweede video. |
| Video faalt of geen eerste frame na 2,5 s | Schakel naar eind-PNG; release player; wacht op app-ready. |
| Video blijft hangen | Na circa 11 s actieve afspeeltijd fallback naar eind-PNG; watchdog is alleen voor de video, nooit voor app-ready. |
| App-initialisatie faalt | Gebruik bestaande foutmelding/retry (over het stilstaande beeld of op bestaande error-route); geen oneindig verborgen fout. |
| Back/exit of lifecycle stop | Stop/pauzeer passend bij bestaande lifecycle, annuleer watchdogs; release bij definitief verlaten. Niet op de achtergrond afspelen. |

## State machine (pseudocode; pas aan aan bestaande architectuur)

```kotlin
// Persist within startup session, not across unrelated routes.
// Compose draws state; callbacks are dispatched to the same serialized reducer.
var appReady = false
var introDone = false
var exiting = false
var terminalError = false
var visualState = FIRST_FRAME

onFirstVideoFrame {
    if (!introDone && !exiting && !terminalError) visualState = VIDEO
}
onAppReady {
    appReady = true
    maybeExit()
}
onVideoEndedOrFailed {
    if (introDone || exiting || terminalError) return
    // Ensure an opaque, decoded bitmap is drawn OVER the video first.
    visualState = END_FRAME
    introDone = true
    // On next confirmed draw/frame, detach video output and release the player.
    // Avoid a black intermediate frame, including on SurfaceView.
    maybeExit()
}
maybeExit {
    if (appReady && introDone && !exiting && !terminalError) {
        exiting = true
        // Render Home behind the opaque still, then fade the still out over 350ms.
        // Navigate/commit once, restore normal D-pad focus only after transition.
    }
}
```

Gebruik voor Media3 `Player.STATE_ENDED` in `onPlaybackStateChanged` en `onPlayerError` als triggers. `onRenderedFirstFrame` kan worden gebruikt om de start-overlay weg te halen. Registreer en verwijder listeners lifecycle-bewust, bijvoorbeeld met `DisposableEffect`. Laat de reducer ook een expliciete app-error en verlaten van de splash verwerken. Maak een idempotente release en voorkom callbacks van een oude sessie via een session-id. De wachtroutine moet ook werken als `appReady` al true is voordat een listener wordt geregistreerd. De hierboven genoemde pseudocode is geen drop-in Kotlin-bestand.

## Beeld, positionering en overgang

- Gebruik voor video en beide stills identieke 16:9 bounds, gecentreerd, zonder afzonderlijke schaalcorrectie. Voor 1080p/4K schaal proportioneel; op afwijkende beeldverhoudingen fit met zwarte balken in plaats van vervormen. `ContentScale.Fit` voor PNG en overeenkomstige fit-resize voor de video.
- Cache en predecodeer de start- en eind-PNG vóór de overgang; geen image decode op elke recompositie. Geen logo dubbel boven de video; de video en laatste PNG bevatten het Hamon-woordmerk al.
- Het laatste circa 0,8 s van de video is statisch. Toon de geëxtraheerde laatste PNG vóór het loskoppelen van de videosurface. Vertrouw niet uitsluitend op het door de decoder vasthouden van een frame: dat kan per apparaat anders zijn. Controleer kleurverschillen door hardwaredecoder/TV; de PNG is het gedecodeerde FFmpeg-frame.
- De standaard overgang is een 350 ms crossfade van de statische eind-PNG naar Home met de bestaande Silver Edge-menubalk. Animeer een Compose-overlay, niet de SurfaceView-alpha (werkt niet consistent op oudere apparaten). Laat Home zo mogelijk al achter de overlay klaarstaan zonder een extra providerstream te starten.
- Optioneel: laat het woordmerk in 500–550 ms naar de echte bounds linksboven bewegen, met de clean plate en de transparante logo-PNG uit dit pakket. Het startgebied is in `manifest.json`; transformeer beide naar dezelfde viewport. De eind-PNG heeft een ingebakken logo, dus wissel eerst naar clean plate + logo-overlay op exact dezelfde positie. Gebruik bij een zichtbare naad de standaard crossfade. Verberg het echte headerlogo tot het losse logo is aangekomen. Niet verplicht voor eerste integratie.
- Geen realtime blur, shaders, frame-by-frame PNG-afspelen of animatie van de statische Notare-lijn. Het renderen van de video is lokaal en hardware-acceleratie verdient de voorkeur. Geen audiofocus nodig; nooit een smeedgeluid toevoegen zonder akkoord. Respecteer bestaande accessibility-instellingen.

## Testmatrix vóór release

1. Koude start: app ready na 2, 5, 8, 15 en 30 s; controleer dat elke sessie één intro heeft en alleen na ready naar Home gaat. Na 8 s staat het eindbeeld stil, geen zwarte flash en geen herhaling.
2. Forceer een decoderfout, timeout en ontbrekende resource; eind-PNG blijft zichtbaar en app kan alsnog starten. Test expliciete app-error/retry.
3. Verlaat de splash tijdens afspelen, pauzeer/hervat de app en controleer player-release, watchdogs, focus en navigatie. Geen automatische nieuwe intro bij gewone warm resume.
4. Test op de echte trage Android TV-box, 1080p en 4K. Controleer dropped frames, hardwaredecode, zwartniveau, kleurverschil video/still, CPU/RAM en startupduur. Verifieer dat de bestaande IPTV-streamlimiet van één onaangetast blijft.
5. Behoud app package-id, signing, releaseworkflow en alle functionele logica. Rapporteer wijzigingen en testresultaten. Bouw geen APK/release en push geen wijziging zonder expliciete opdracht.

## Herkomst en grenzen
De video is een filmische montage van bestaande gegenereerde smeedbeelden (oorspronkelijke GIF: 12 frames, 414×309), met subtiele camerabeweging, korte overvloeiingen, een high-res Silver Edge-slotbeeld en bestaand Hamon-woordmerk. De eerste shots zijn dus opgeschaald en hebben geen echte 30 unieke gefilmde beelden per seconde. Het smeden is artistiek gesuggereerd, geen documentaire instructie. De video is met FFmpeg gecontroleerd op 8 s, 240 frames, 30 fps en H.264; laatste PNG uit frame 239 geëxtraheerd. De daadwerkelijke Android-integratie, hardwaredecode en naadloze overgang zijn nog niet getest op de TV.
