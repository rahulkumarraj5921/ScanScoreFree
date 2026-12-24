# ScanScoreFree — Master Design System (`MASTER.md`)

> **Source**: Generated with `ui-ux-pro-max` skill (`--design-system`, `--tokens dtcg`, `--stack jetpack-compose`, `--domain ux`) on **2026-12-24**, adapted to preserve ScanScoreFree's established **Emerald & Sage** brand identity with full **Light + Dark Material 3** token parity.
> **Note**: The bundled `search.py --persist --preview` writer failed in Termux Python 3.14 (`os.link` unavailable on Android bionic libc); this file, `tokens.json`, and `preview.html` were written directly from the verified CLI outputs.

---

## 1. Visual Direction (`ui-ux-pro-max` CLI Baseline)
- **Style**: Minimalism & Swiss Style — clean, functional, crisp geometric cards, high contrast, zero clutter, zero 3D effects or heavy blur.
- **Pattern**: Product Demo + Features (adapted for native Android mobile utility: Hero status header → Quick action split bar → 3×2 Feature grid → Directory card → Primary CTA).
- **Mode Support**: Light (`#F1F5F2` sage canvas) & Dark (`#0D1511` deep forest canvas).
- **Stack Rules (`jetpack-compose`)**:
  1. **Theming (High)**: Centralize all colors, typography, spacing, and shapes in `Theme.kt` (`MaterialTheme` / `ScanColors` / `ScanSpacing` / `ScanShapes`). Avoid hardcoded hex literals inside composables.
  2. **Dark Mode (Medium)**: Read surfaces and text from `MaterialTheme.colorScheme` so Light/Dark switches cleanly.
  3. **Accessibility (Medium)**: Provide `contentDescription` for meaningful/interactive icons, use `null` for decorative icons beside visible text, keep touch targets `>= 48dp`, and never rely on color alone.
- **CLI Raw Baseline Reference (unbranded)**: Primary `#1E293B`, Secondary `#334155`, Accent `#2563EB`, Background `#F8FAFC`, Foreground `#0F172A`, Muted `#475569`, Border `#E4E5E7`, Destructive `#DC2626`, Font `Inter`. *(Preserved in `tokens.json` metadata; Emerald/Sage brand tokens below are active in the app so visual identity stays consistent.)*

---

## 2. Color System (WCAG 2.1 Verified)

### Light Theme (`LightColors` — Default)
| Token (`ScanColors` / M3 Role) | Hex | Paired Background | Contrast Ratio | WCAG Status |
|---|---|---|---|---|
| `EmeraldPrimary` (`primary`) | `#154738` | `#FFFFFF` / `#DCEEE4` | `10.55:1` / `8.74:1` | AA (PASS) |
| `EmeraldDark` (`onPrimaryContainer`) | `#0E3328` | `#E2EFE9` / `#DCEEE4` | `11.66:1` / `11.42:1` | AA (PASS) |
| `EmeraldSoft` (`primaryContainer`) | `#E2EFE9` | — | — | Surface |
| `PromoSurface` | `#DCEEE4` | — | — | Banner Surface |
| `PromoBorder` | `#BBD9C9` | — | — | Banner Border |
| `HeaderMintAccent` | `#86EFAC` | `#0E3328` | `9.82:1` | AA (PASS) |
| `SageBackground` (`background`) | `#F1F5F2` | — | — | Canvas |
| `CardWhite` (`surface`) | `#FFFFFF` | — | — | Card Surface |
| `SoftSurface` (`surfaceVariant`) | `#F7FAF8` | — | — | Subtle Surface |
| `BorderSage` (`outline`) | `#DCE6E0` | — | — | Divider/Border |
| `InkText` (`onBackground` / `onSurface`) | `#16221C` | `#FFFFFF` / `#F1F5F2` | `16.41:1` / `14.91:1` | AA (PASS) |
| `MutedText` (`onSurfaceVariant`) | `#5D6F66` | `#FFFFFF` / `#F1F5F2` | `5.34:1` / `4.85:1` | AA (PASS) |
| `PassGreen` (fills / rings) | `#1A9E5A` | `#FFFFFF` | `3.45:1` | UI / Large |
| `PassGreenText` (text / tile icon / CTA) | `#137A45` | `#FFFFFF` / `#E4F6EC` | `5.39:1` / `4.80:1` | AA (PASS) |
| `PassGreenSoft` (`secondaryContainer`) | `#E4F6EC` | — | — | Soft Surface |
| `AmberWarn` (rings / accents) | `#E08B00` | `#FFFFFF` | `2.67:1` | ⚠️ Accent only — do NOT use for text |
| `AmberWarnText` (text / tile icons) | `#9A5B00` | `#FFFFFF` / `#FFF3DA` | `5.43:1` / `4.93:1` | AA (PASS) |
| `AmberWarnSoft` | `#FFF3DA` | — | — | Soft Surface |
| `WrongRed` (`error`) | `#D9383A` | `#FFFFFF` | `4.59:1` | AA (PASS) |
| `WrongRedText` (on soft chip) | `#B91C1C` | `#FDEAEA` | `5.59:1` | AA (PASS) |
| `WrongRedSoft` | `#FDEAEA` | — | — | Soft Surface |
| `SetPurple` (`tertiary`) | `#6B46B5` | `#EDE7F8` | `5.49:1` | AA (PASS) |
| `SetPurpleSoft` | `#EDE7F8` | — | — | Soft Surface |
| `InfoBlue` | `#2563EB` | `#E8F0FE` | `4.51:1` | AA (PASS) |
| `InfoBlueText` | `#1D4ED8` | `#E8F0FE` | `5.85:1` | AA (PASS) |
| `InfoBlueSoft` | `#E8F0FE` | — | — | Soft Surface |
| `TilePrintFg` / `TilePrintBg` | `#0369A1` / `#E0F2FE` | `#E0F2FE` | `5.17:1` | AA (PASS) |
| `TileTipsFg` / `TileTipsBg` | `#0F766E` / `#CCFBF1` | `#CCFBF1` | `4.86:1` | AA (PASS) |

### Dark Theme (`DarkColors` — Material 3 Ready)
| Token | Hex | Paired Background | Contrast Ratio | WCAG Status |
|---|---|---|---|---|
| `primary` | `#5CD69A` | `#0D1511` | `10.9:1` | AA (PASS) |
| `onPrimary` | `#0A261B` | `#5CD69A` | `9.2:1` | AA (PASS) |
| `primaryContainer` | `#12382B` | — | — | Container |
| `onPrimaryContainer` | `#E6EEE9` | `#12382B` | `11.5:1` | AA (PASS) |
| `background` | `#0D1511` | — | — | Canvas |
| `surface` | `#15211B` | — | — | Card Surface |
| `surfaceVariant` | `#1E2E26` | — | — | Subtle Surface |
| `onBackground` / `onSurface` | `#E6EEE9` | `#0D1511` / `#15211B` | `15.69:1` / `14.05:1` | AA (PASS) |
| `onSurfaceVariant` | `#A3B5AB` | `#15211B` / `#0D1511` | `7.71:1` / `8.61:1` | AA (PASS) |
| `outline` | `#2C4136` | — | — | Border/Divider |
| `error` | `#F87171` | `#15211B` | `5.9:1` | AA (PASS) |
| `onError` | `#450A0A` | `#F87171` | `5.3:1` | AA (PASS) |

---

## 3. Typography (`Inter` / System Sans Fallback)
*Offline APK keeps zero bundled font bloat; uses clean geometric `FontFamily.SansSerif` mapped to the Inter scale (or drop `inter_*.ttf` into `res/font/` if custom bundling is desired later).*

| M3 Style | Weight | Size | Line Height | Usage |
|---|---|---|---|---|
| `headlineMedium` | Bold (`700`) | `24.sp` | `30.sp` | Screen hero titles |
| `titleLarge` | Bold (`700`) | `20.sp` | `26.sp` | App bar & promo headline |
| `titleMedium` | SemiBold (`600`) | `16.sp` | `22.sp` | Card titles & primary CTA |
| `bodyLarge` | Normal (`400`) | `15.sp` | `21.sp` | Body copy & list titles |
| `bodyMedium` | Normal (`400`) | `13.5.sp` | `19.sp` | Secondary descriptions |
| `labelMedium` | SemiBold (`600`) | `12.sp` | `16.sp` | Chips, pills, grid labels |

---

## 4. Spacing, Shape & Touch Targets (`4/8dp` Rhythm)
- **Spacing (`ScanSpacing`)**: `xs = 4.dp`, `sm = 8.dp`, `md = 12.dp`, `lg = 16.dp`, `xl = 24.dp`, `xxl = 32.dp`.
- **Shapes (`ScanShapes`)**: `small = 10.dp`, `medium = 14.dp`, `large = 16.dp`, `extraLarge = 28.dp`, `pill = 50%`.
- **Touch Targets (`ScanTouchTargets`)**: Minimum interactive size `48.dp` on Android; minimum gap between adjacent targets `8.dp`.

---

## 5. Motion & Interaction Guidelines
- Micro-interactions: `150–250ms` subtle opacity/color/elevation transitions; **never shift layout bounds** on tap.
- Disabled controls: visually reduced emphasis + native `enabled = false` semantics.
- Form validation: prefer actionable inline errors over silently pre-disabled primary CTAs.

---

## 6. Anti-Patterns to Avoid
- Hardcoded per-screen `Color(0xFF...)` hex literals (use `ScanColors` / `MaterialTheme.colorScheme`).
- Using `#E08B00` (`AmberWarn`) or `#D97706` directly for small text on white/cream (`< 3:1` FAIL — use `AmberWarnText` `#9A5B00`).
- Emoji as structural navigation/settings icons (use Material Rounded vector icons).
- Interactive `IconButton` / clickable chip smaller than `48.dp`.
- Red/green hue alone for pass/fail/doubt states without accompanying icon or text label.
