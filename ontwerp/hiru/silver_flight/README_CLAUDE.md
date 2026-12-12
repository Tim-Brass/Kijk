# HIRU — Silver Flight
Opening en laadscherm voor Android TV. Gebaseerd op het goedgekeurde zilverblauwe HIRU-logo en de Silver Wing-huisstijl.

## Bestanden
- `hiru_intro_1080p.mp4`: intro 3,2 s, 1920×1080, 30 fps, H.264, zonder audio. Eenmalig afspelen.
- `hiru_loading_loop_1080p.mp4`: 1,8 s, zelfde formaat/codec, naadloos ontworpen periodieke laadlus. Alleen herhalen zolang de app niet gereed is.
- `hiru_intro_preview.gif`: verkleinde demonstratie, niet gebruiken in productie.
- `hiru_loading_still.png`: statische fallback.
- `hiru_background.png`: achtergrond op 1920×1080.
- `hiru_logo.png`: samengesteld logo 986×365 RGBA.
- `hiru_swallow_layer.png`, `hiru_wordmark_layer.png`, `hiru_tagline_layer.png`: transparante deelassets die op de onderstaande posities samen het oorspronkelijke logo vormen. Gebruik als alternatief voor video.

## Implementatie
Behoud de bestaande applicationId, signing key, instellingen, navigatie, sportlogica, caching en stream lifecycle. Pas alleen de cold-start branding aan. Toon de intro alleen bij een koude start, niet bij zappen, tabwissels of terugkeer uit de speler. Laat initialisatie parallel lopen; voeg nooit een kunstmatige wachttijd toe. Als de app gereed is, ga met een korte fade (~150 ms) direct naar de bestaande homepagina, ook als de intro nog niet klaar is. Bij fouten een bestaand foutscherm of fallback gebruiken; geen eindeloze laadlus bij een definitieve fout.

MP4: gebruik lokale resources en bestaande Media3 infrastructuur alleen als dit de performance niet verslechtert. Eén speler voor intro/laadlus; geef die vrij vóór een IPTV-stream wordt geopend. De intro bevat geen netwerkverkeer of audiotrack. Gebruik desgewenst één playlist met de intro eenmalig en de tweede clip in repeat-one. Test op echte tv of de overgang geen decoder-gap heeft; bij een zichtbare hapering statische fallback of native Compose gebruiken. Android 12+ systeemsplash blijft een korte aparte systeemweergave; speel de eigen animatie in de app-content af.

## Aanbevolen native alternatief (geen videodecoder)
Gebruik één Canvas/Box, schaal het hele 1920×1080 referentiecanvas uniform met behoud van 16:9. Ontwerp-coördinaten in px:
- achtergrond: 0,0; 1920×1080
- zwaluw eindpositie: 467,331; 489×338
- woordmerk: 956,331; 497×338
- slogan: 467,669; 986×27
- laadlijn: x=840..1080, y=755; 3 px dik; highlight midden=960+80*sin(2πt/1.8), zachte blauwe gloed #0A84FF / #40A0FF.

Tijdlijn in seconden:
- 0.08–1.63: zwaluw schuift vanuit links, lichte stijging, ease-in-out; opacity 0→1 tussen .12 en .48. Voeg afnemend blauw lichtspoor achter de zwaluw toe (geen herhaalde zware blur per frame; cache gloed).
- 1.10–2.02: onthul woordmerk van links naar rechts met een zachte maskerrand. 
- 1.95–2.50: slogan fade-in en 8 px omhoog naar eindpositie.
- 2.42–3.04: laadlijn verschijnt; lichtpunt loopt vloeiend heen en weer; blijf bewegen zolang status Loading is.
- Bij Ready: annuleer animatie, fade naar home. Bij animaties uitgeschakeld: statisch logo.

Gebruik Animatable/graphicsLayer/drawWithCache en verplaats alleen wat beweegt; geen grote bitmapallocaties per frame. Laadstatus komt uit de bestaande ViewModel, niet uit de animatieklok. Geen fictieve percentages. Geen nieuw netwerkverkeer, geen extra IPTV-stream. 

## Acceptatie
- Controleer cold-start, snelle start, langzame start, offline/fout, back en lifecycle.
- Test 1080p en 4K op Android TV, inclusief vloeiende overgangen en decoder resource release.
- Geen regressie in startup latency of zapsnelheid.
- Geen release publiceren zonder toestemming.

De videobestanden zijn lokaal gerenderd en gecontroleerd met ffprobe. De Android TV integratie zelf is niet uitgevoerd of getest. De vogel beweegt als het bestaande metalen logo (geen natuurlijke vleugelslag of nieuw 3D-model).
