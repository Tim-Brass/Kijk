# Opdracht voor Claude

Gebruik het bijgevoegde **NORIA**-pakket om mijn bestaande Android TV IPTV-app een complete nieuwe, avontuurlijke premium-huisstijl te geven, geïnspireerd op Jules Verne, Indiana Jones en Jumanji.

Lees eerst `README_CLAUDE.md` volledig. `assets/` zijn de echte bouwassets, `previews/` toont de bedoelde layout en staten, en `references/` bevat de eerdere sfeer- en conceptbeelden. Als voorbeelden elkaar tegenspreken, is de README leidend. Behoud de huidige horizontale topnavigatie; introduceer geen game-menu of sidebar.

Voeg NORIA toe als selecteerbaar thema naast de bestaande stijl waar mogelijk, zonder bestaande routes, gegevens, package ID of streaminglogica te wijzigen. Bouw de menubalk, achtergronden, woordmerk, iconen, banners, knoppen, toggles, tegels en het Compose-laadscherm in de bestaande code. Zorg dat **actieve pagina en D-pad-focus onafhankelijke toestanden zijn**: als Thuis actief is en Films focus heeft, blijft Thuis subtiel goud gemarkeerd; Films krijgt de heldere goudrand. Pas na OK verandert de actieve pagina. Houd hetzelfde onderscheid bij switches.

De laadanimatie draait het kompas/waterrad in de O, zolang de echte initialisatie loopt. Bij gereed stopt het rad rustig en gaat het logo naar de menubalk. Geen neppercentage, geen extra wachttijd en geen tweede player/stream.

Analyseer de repo, gebruik de meegeleverde assets en implementeer dit in een afzonderlijke branch of duidelijke commitgrens. Behoud bestaande optimalisaties, functionaliteit en navigatie; test alle UI-states en de cold/warm/error-startscenario's. Bouw lokaal en rapporteer wijzigingsbestanden, build-/testresultaten en eventuele resterende hardwaretests. Publiceer geen release zonder mijn toestemming.
