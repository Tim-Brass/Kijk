# HIRU — Silver Wing Top Menu Package for Claude

This package defines the **Silver Wing** direction for the HIRU Android TV app.
The goal is to **replace the old Hamon sword-blade top menu** with a new, more aerodynamic, aviation-inspired top menu while **keeping the existing Silver Edge/HIRU brand language**.

## Core idea
- Brand: **HIRU**
- Visual metaphor: **a forged metallic wing**
- Tone: premium, fast, precise, calm, technical
- Keep: dark cinematic background, polished silver metal, blue accent glow, minimalist tvOS-like layout
- Avoid: literal Japanese theming, heavy ornament, fantasy effects, clutter

## What Claude should build
Claude should implement a new **top menu system** for the HIRU app based on the provided concept board.
The rest of the app may stay visually consistent with the existing Silver Edge assets unless a small adjustment is needed for harmony.

### Deliverables to implement in the app
1. **Top menu background graphic**
   - Final asset target: **1920 × 220 px**
   - 32-bit PNG with transparency
   - Lower 20–25% should softly fade into transparency or the app background color (#0B0B0F)
   - The shape should feel like a **sweeping metallic wing ribbon** rather than a sword blade
   - Material: brushed titanium / polished silver
   - Blue light accents should be subtle and integrated into the wing edges
   - No text baked into the background image

2. **Top menu layout**
   - Left: HIRU logo
   - Center: primary navigation items
     - Thuis
     - Live
     - Gids
     - Films
     - Series
   - Right: utility icons
     - Search (vergrootglas)
     - Settings (tandwiel)
     - Profile/account or exit (depending on current app logic)
   - Keep the navigation horizontal.
   - Maintain clear spacing and readability for TV use.

3. **Navigation states**
   Claude should implement distinct visual states:
   - Default
   - Hover/focus (D-pad focus)
   - Selected / active page
   - Pressed
   - Disabled

   Preferred behavior:
   - **Focus**: bright blue glow and clear pill/button emphasis
   - **Active page**: subtle underline or active accent even when focus is elsewhere
   - **Active + focus**: strongest state
   - **Pressed**: slightly darker / compressed / stronger inner glow
   - **Disabled**: dimmed, low contrast

4. **Animation behavior**
   Use the startup storyboard as inspiration.
   Suggested startup sequence:
   1. A swallow / light streak enters from left
   2. The streak forms the Silver Wing bar
   3. The menu background completes
   4. Logo and menu items appear
   5. The bar becomes interactive

   Menu interaction animation:
   - A soft light reflection can glide along the wing during startup or idle, but keep this subtle.
   - Focus changes should animate in ~150–220 ms.
   - A light trail may travel between selected menu items, but keep it restrained.

## Visual rules
- Background color: around **#0B0B0F**
- Accent blue: around **#0A84FF / #40A0FF**
- Metal tones: cool silver / titanium
- Typography: clean, rounded, modern sans-serif
- Overall feel: **luxury aerospace tech**, not gaming, not sci-fi excess

## What to preserve from existing HIRU/Hamon app
- Existing HIRU logo and symbol
- Existing overall dark premium UI
- Existing home layout, tiles, performance logic, navigation logic
- Existing smart-home, sports, and content sections unless UI polishing is needed

## Recommended implementation approach
- Build the new top menu as a reusable component, e.g. `HiruSilverWingTopBar`
- Separate structure from skin:
  - background wing layer
  - logo layer
  - nav item component
  - utility icon component
  - selection/focus animation layer
- Keep it themeable if possible
- Avoid hardcoding text into bitmap backgrounds

## Assets included
- `reference/silver_wing_design_board.png` — main concept board
- `previews/silver_wing_menu_main.png` — top menu crop
- `previews/silver_wing_states_and_variants.png` — states and variants crop
- `previews/silver_wing_startup_storyboard.png` — startup storyboard crop
- `branding/hiru_logo_horizontal.png`
- `branding/hiru_logo_with_tagline.png`
- `branding/hiru_symbol.png`
- `branding/hiru_wordmark.png`
- `previews/hiru_brand_assets.png`

## Acceptance criteria
- The old sword-blade menu is replaced by the new Silver Wing menu.
- The HIRU logo remains sharp and premium.
- Text remains readable on TV at normal viewing distance.
- Focus state is immediately obvious.
- Active page remains visible even when another item is focused.
- The top bar blends cleanly into the background below.
- No loss of responsiveness or navigation performance.
- No release should be published without user approval.
