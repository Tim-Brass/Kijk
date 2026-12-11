# NORIA — Sport Collection + Tile Frames

Dit pakket is een aanvulling op de bestaande NORIA-huisstijl van de Android TV-app. Het bevat zes nieuwe sportachtergronden en de volledige, eerder goedgekeurde Tile Frame Collection (75 PNG + 75 SVG). Gebruik de assets, niet de previews, in de app. De bestaande zichtbaarheid, volgorde, timing, dataproviders, navigatie en streaminglogica zijn leidend; geen nieuwe sportlogica of extra kaarten afdwingen.

## 1. Bestanden en mapping

`SPORT_ASSET_MANIFEST.json` bevat de zes achtergrondpaden. Alle achtergronden zijn 960×420 px, RGB PNG, zonder ingebakken UI-tekst, clublogo's, scores, wedstrijdtijden of focuskader. De beelden zijn gegenereerde illustraties, geen officiële stadionfoto's of officiële sportlogo's. De bron was een zesdelige compositie; de afzonderlijke afbeeldingen zijn uitgesneden, opgeschaald en licht gedimd voor leesbaarheid. Gebruik officiële/bestaande logo-assets uit de app.

| Bestaande kaart/context | Achtergrond in `assets/sports/` |
|---|---|
| Eredivisie-klassement of competitiekaart | `noria_sport_eredivisie.png` |
| Champions League-klassement of wedstrijdcontext | `noria_sport_champions_league.png` |
| PSV-wedstrijdkaart (Eredivisie of generieke clubcontext) | `noria_sport_psv.png` |
| Nederlands elftal | `noria_sport_nederlands_elftal.png` |
| F1-kaart | `noria_sport_f1.png` |
| EMK jeugdvoetbal | `noria_sport_emk.png` |

Voor een PSV-wedstrijd in Champions League-context heeft `champions_league` voorrang op `psv` als artwork; PSV en de tegenstander blijven als dynamische logo's en namen zichtbaar. Wanneer een competitie/kaarttype in de huidige app een andere semantiek heeft, map die op de bovenstaande assets zonder de bestaande regels voor tonen/verbergen te wijzigen. Gebruik bestaande enums en stabiele IDs, niet losse UI-labels of hardcoded speeldagen. Onbekend type: behoud bestaande NORIA-neutrale achtergrond. Nooit op basis van een logo in een foto bepalen welke wedstrijd getoond wordt. F1 verschijnt alleen volgens de huidige raceplanning-logica. Eredivisie, Champions League en Oranje verschijnen volgens de bestaande wedstrijd-/competitielogica. EMK volgt de bestaande jeugdvoetbal-logica. De zes afbeeldingen zijn een assetbibliotheek, geen opdracht om zes kaarten tegelijk te tonen.

## 2. Vormgeving per kaart

- **Eredivisie:** bestaande titel/logo, speelronde, clubkolom en bestaande W/Ptn of andere actuele kolommen. Behoud PSV-markering als de bestaande UI die heeft; gebruik warm messing/amber in plaats van generieke blauwe of felle roze styling. Voeg achter de volledige tabel zo nodig een lokale scrim toe; schaal is decoratief.
- **Champions League:** zilveren beker en nachtstadion als sfeermateriaal. Dynamisch competitielogo, clublogo's, titel, datum, tijd, status/score of klassement volgens bestaande component. Geen hardcoded tegenstander.
- **PSV:** behoud wedstrijdkaart met beide echte clublogo's in gelijke maat, beide namen, bestaande datum/aftraptijd en eventuele live-status. Achtergrondstadion is illustratief; rood-wit blijft herkenbaar. Voor Europese wedstrijden gebruik competitieachtergrond zoals hierboven.
- **Nederlands elftal:** oranje doek, heraldische leeuw en warme stadionreflectie. Gebruik het bestaande officiële KNVB/Oranje-logo, tegenstander, tijd en bestaande status als aparte UI.
- **F1:** donkere datazone links; racewagen en chronometer rechts. F1-logo, race-/sessienaam, datum/tijd en daadwerkelijke circuitplattegrond uit de huidige app als afzonderlijke lagen. Circuitlijn in messing/goud (#E8BD70) indien dit kan zonder semantische kleuren te verliezen. Geen fictief circuit in de achtergrond. Geen hardcoded race-informatie.
- **EMK:** voetbalveld bij zonsopkomst. Behoud beide kolommen voor JO9-1 en JO11-2, thuis/uit, tijden, tegenstanders en datum indien beschikbaar. Origineel EMK-logo uit de bestaande app. Leg tekst en logo over scrims waar nodig; decoratieve voetbal rechts mag geen data verdringen.

Alle kaarten behouden huidige positie, content, logische afmetingen en volgorde. Donkere achtergronden, primaire tekst #F5E9D1, secundaire tekst #D9C6A7, messing #BC914F, goud #E8BD70, focus #FFE0A0. Statuskleuren (bijv. live rood of echte score-/wedstrijdstatus) behouden hun betekenis. Geen faux vintage lettertype voor tabellen; gebruik bestaande leesbare TV-typografie. Niet alleen kleur gebruiken om focus of live-status aan te duiden.

## 3. Tegelkaders (inbegrepen)

Lees `tile_frames/README_CLAUDE.md` en `tile_frames/ASSET_MANIFEST.json`. De volledige eerdere collectie is gekopieerd, zonder opnieuw ontwerpen of wijzigen. Voor sport standaard `compass/wide`: logische inhoud 960×420 px, kadercanvas 1008×468 px, contentrect (24,24,960,420), radius 22 px. PNG is runtime, SVG aanpasbare bron. Alle staten hebben identieke geometrie. Voor een afwijkende werkelijke sporttegelverhouding: gebruik passende bestaande ratio of genereer het frame op de werkelijke verhouding vanuit SVG; behoud layout, vermijd non-uniform rekken. Achtergrond `ContentScale.Crop` op de contentbox mag indien nodig, kader nooit croppen.

Laagvolgorde: achtergrond → eventuele lokale donkere scrim → runtime sportcontent → transparant frame. Geen focus/click op de overlay; geen aparte semantiek. Schaal content en frame gezamenlijk, niet afzonderlijk. Bij uniforme schaal s = actualWidth / 960 heeft de overlay buitenmarge 24*s per zijde en radius 22*s. Verifieer hoogte/ratio. Root niet clippen, enkel content clippen. Laat ruimte voor de glow, gebruik bestaande focus-restoration en zIndex. De oude algemene frame-instructie bevat uitgebreidere Compose-richtlijnen. Gebruik `normal`, `active`, `focused`, `active_focused`, `disabled` volgens echte state; focus staat los van live, favoriete club of status. Een kaart met een geplande race of wedstrijd is niet automatisch `active`. Eén focusrand, geen dubbele runtime glow. Schaal ca. 1.03 in 150 ms alleen als bestaande component nog niet schaalt. Reduced motion respecteren.

## 4. Integratie

1. Inspecteer bestaande sportcomponenten, datastructuren en zichtbaarheidsregels. Maak geen nieuwe providers of timers voor een cosmetische aanpassing.
2. Voeg de zes PNG's toe aan een NORIA-specifieke resource namespace, bijvoorbeeld `res/drawable-nodpi/noria_sport_*.png`. Neem de benodigde frame-PNG's uit `tile_frames/assets` op met unieke resourcenamen. Bewaar SVG's, manifesten, previews en bronillustraties buiten APK.
3. Gebruik een expliciete mapping (enum/ID → resource ID) en de bestaande image caching. Geen resource lookup of decoderwerk bij iedere recompositie. Hergebruik stabiele keys en bestaande card content/focus handlers.
4. Breng de kaders ook op andere NORIA-tegels aan volgens het framepakket: Compass voor media/zenders, Leather voor utility, Map Corners voor hero/welkomstbalk. Niet op iedere EPG-cel of fullscreen player. Andere thema's onveranderd.
5. Zorg dat decoratieve hoeken op de Thuis-achtergrond niet de sportdata, nieuws-ticker of focusrand overlappen. Zet decoratie achter de content of verminder de maat/opacity waar nodig.
6. Houd de bestaande kaartlogica intact, inclusief raceplanning, competitiecontext, Oranje, jeugdvoetbal, ontbrekende data en loading/error states. Bestaande aanklikacties en remote focus order blijven gelijk; geen nieuwe autoplay, stream of achtergrondfetch.

## 5. Acceptatiecriteria

- Screenshot van NORIA Thuis met iedere relevante sportkaart (testfixtures mogen lokaal, geen vaste data in productie).
- Test met F1 zichtbaar en niet zichtbaar; competitiekaart wisselt volgens bestaande logica, geen lege plek of onbedoelde kaart erbij.
- PSV zowel binnenlands als Europees; Nederlands elftal; EMK beide teams; geen fixture, ontbrekende logo's, lange tegenstandernamen en live/wedstrijd voorbij.
- Gelijke bestaande tegelformaten, leesbare standen/gegevens op 1080p en 720p, geen glow clipping of verschuiven van omliggende tegels; actieve en focus-state afzonderlijk getest.
- Geen regressie in D-pad, scroll, Back, caching, snelheid, streamlimiet of andere thema's. Lokale build en indien mogelijk screenshot/performance-test op Android TV.
- Geen release publiceren zonder toestemming. Dit pakket bevat artwork en specificaties, geen aan de repo geteste of compileerbare applicatiecode.

## 6. Previews

`previews/sport_collection.png` en `previews/sport_frame_states.png` tonen de echte backgrounds met de bestaande kaders en voorbeeldlabels. Deze teksten zijn alleen ter illustratie. De bestanden onder `assets/sports/` bevatten geen UI-labels. Alle overige framepreviews en referenties staan in `tile_frames/`.
