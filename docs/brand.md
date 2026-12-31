# CALTRACKER brand: the mark and the colours

Both are taken from what the app already looks like. Nothing here is a new palette laid over the old
one: the accent and surfaces are the exact values in `ui/Theme.kt`, and the mark is the calorie ring
the dashboard and log screen already draw.

## The mark

A charcoal ground (the app surface, `#1B1B18`, a shade above a dark home screen so the tile keeps an edge) with an amber ring open at the top right. It reads as a C for CALTRACKER and as the
app's own calorie ring at the same time, and it survives every launcher mask because the ring sits
inside the adaptive icon's safe zone: radius 20 units of a 108-unit canvas, where the safe circle is
33 units.

Files:

- `android/app/src/main/res/drawable/ic_launcher_foreground.xml` - the ring, adaptive foreground.
- `android/app/src/main/res/drawable/ic_launcher_monochrome.xml` - the same ring for themed icons
  (Android 13+), one colour so the launcher can tint it.
- `android/app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` and `ic_launcher_round.xml` - the
  adaptive icon: background colour, foreground, monochrome.
- `android/app/src/main/res/drawable/ic_launcher_legacy.xml` - the same mark with its own rounded
  ground, for launchers older than Android 8 that apply no mask.
- `android/app/src/main/res/values/colors.xml` - `ic_launcher_background` `#1B1B18`,
  `ic_launcher_accent` `#D98B3A`.
- `scripts/generate-icon.py` - draws the geometry and renders every preview (launcher size, large, on
  light and dark home screens, through the circle, squircle and teardrop masks).

Wiring it into the manifest is one line each: `android:icon="@mipmap/ic_launcher"` and
`android:roundIcon="@mipmap/ic_launcher_round"`, replacing the current `@drawable/ic_launcher`.

## Colours

Dark is the app's default and the one the icon is built for; light is supported and shares the accent.

| Role | Dark | Light | Where it is used |
| --- | --- | --- | --- |
| Accent | `#D98B3A` | `#B86C1F` | Primary actions, the calorie ring, selected states |
| Accent ink | `#17140F` | `#FFFFFF` | Text and icons on the accent |
| Background | `#121210` | `#F7F6F2` | Screen background |
| Surface | `#1B1B18` | `#FFFFFF` | Cards |
| Surface raised | `#242420` | `#EFECE4` | Sheets and raised cards |
| Sunken | `#0E0E0C` | `#ECEAE2` | Inputs, tracks, wells |
| Text | `#F3F1EA` | `#1A1A17` | Body text |
| Secondary text | `#B7B2A9` | `#54524C` | Captions and labels |
| Muted text | `#948F86` | `#6B6860` | Eyebrows, hints |
| Positive | `#6AA87D` | `#3D7A51` | Under target, on track |
| Warning | `#CF8552` | `#CF8552` | Approaching a limit |
| Danger | `#D2685E` | `#D2685E` | Over target, destructive actions |
| Protein | `#D08B8B` | `#D08B8B` | Macro series |
| Fat | `#C9A86B` | `#C9A86B` | Macro series |
| Carbs | `#87AB85` | `#87AB85` | Macro series |
| Fibre | `#9B958B` | `#9B958B` | Macro series |

The three accents the app offers in settings are sage `#4E9F76` / `#367B58`, copper `#C86D4B` /
`#A85233` and slate `#6894C8` / `#3C699E`; amber is the default and the one the icon uses.
