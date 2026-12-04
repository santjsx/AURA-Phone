# Line Signature Iconography

Line uses a custom **Line Signature** icon system (`ic_line_*`) authored as pure Android `VectorDrawable` XML assets under `app/src/main/res/drawable/` and rendered via [`LineIcon`](../app/src/main/java/com/aura/phone/core/designsystem/components/LineIcon.kt).

## Master Geometry & Rendering Spec

- **Canvas & Live Area**: `24dp x 24dp` (`viewportWidth="24"`, `viewportHeight="24"`), `20x20` primary optical grid with `2dp` perimeter trim.
- **Stroke & Corners**: Uniform `1.8` stroke width with `strokeLineCap="round"` and `strokeLineJoin="round"`; geometric corners use a consistent outer radius (`~2.5`) and inner radius (`~1.25`).
- **Adaptive Tinting**: All icons use `#FFFFFFFF` ink paths so Jetpack Compose `ColorFilter.tint(...)` adapts across both Vice City After Dark surfaces and bright/dark Contact Poster palettes.
- **Filled Variants**: Explicit solid twins exist for active tabs and primary CTAs (`ic_line_recent_selected`, `ic_line_contacts_selected`, `ic_line_call_filled`, `ic_line_call_end_filled`, `ic_line_star_filled`, `ic_line_checkbox_checked`).
- **RTL Mirroring (`android:autoMirrored="true"`)**: Enabled strictly on directional navigation/editing icons (`ic_line_back`, `ic_line_backspace`, `ic_line_chevron_right`, `ic_line_message`, `ic_line_redo`, `ic_line_undo`), and intentionally disabled on phone handsets, rotation arrows, merge/split symbols, and SIM cards.

## Preserved Brand & Carrier Assets

The following drawables are outside the Line Signature outline/solid set and remain untouched:
- **App / Notification Brand Marks**: `ic_aura_launcher`, `ic_launcher_*`, `ic_notification_call`.
- **Carrier SIM Logos**: `ic_sim_airtel`, `ic_sim_bsnl`, `ic_sim_jio`, `ic_sim_vi` (rendered via `SimOrCarrierIcon`, falling back to `ic_line_sim` for unknown carriers).
- **Custom Signature Widget**: `DotGridKeypadIcon` in `FloatingDialerNavigation.kt` / `DotMatrix.kt`.

## Authoring Workflow Attribution

The design-system audit, validation, and SVG build pipeline used the external `generate-icons` agent skill (MIT License, Copyright (c) 2026 Sergio Banhos). All 81 `ic_line_*.xml` icons are original vector works created specifically for Line.

## Runtime Icon Inventory (81 Drawables)

- **Navigation & Shell**: `ic_line_back`, `ic_line_chevron_down`, `ic_line_chevron_right`, `ic_line_chevron_up`, `ic_line_close`, `ic_line_contacts`, `ic_line_contacts_selected`, `ic_line_keypad`, `ic_line_more_horiz`, `ic_line_more_vert`, `ic_line_recent`, `ic_line_recent_selected`, `ic_line_search`, `ic_line_settings`.
- **Telephony & Call Controls**: `ic_line_bluetooth`, `ic_line_call`, `ic_line_call_end`, `ic_line_call_end_filled`, `ic_line_call_filled`, `ic_line_call_incoming`, `ic_line_call_merge`, `ic_line_call_missed`, `ic_line_call_outgoing`, `ic_line_call_swap`, `ic_line_earpiece`, `ic_line_headset`, `ic_line_hold`, `ic_line_mic`, `ic_line_mic_off`, `ic_line_record`, `ic_line_resume`, `ic_line_sim`, `ic_line_speaker`, `ic_line_video`, `ic_line_voicemail`.
- **Contacts, Actions & Editing**: `ic_line_add`, `ic_line_backspace`, `ic_line_block`, `ic_line_check`, `ic_line_checkbox_checked`, `ic_line_checkbox_unchecked`, `ic_line_copy`, `ic_line_delete`, `ic_line_edit`, `ic_line_message`, `ic_line_note`, `ic_line_person`, `ic_line_person_add`, `ic_line_qr`, `ic_line_redo`, `ic_line_reminder`, `ic_line_share`, `ic_line_star`, `ic_line_star_filled`, `ic_line_undo`.
- **Contact Poster Studio**: `ic_line_adjust`, `ic_line_camera`, `ic_line_contact_poster`, `ic_line_flash`, `ic_line_gesture`, `ic_line_layout`, `ic_line_photo`, `ic_line_reset`, `ic_line_rotate`, `ic_line_style`, `ic_line_text`.
- **Settings, Security, Backup & Updater**: `ic_line_accessibility`, `ic_line_backup`, `ic_line_download`, `ic_line_feedback`, `ic_line_folder`, `ic_line_info`, `ic_line_install`, `ic_line_lock`, `ic_line_ringtone`, `ic_line_shield`, `ic_line_shield_verified`, `ic_line_stats`, `ic_line_success`, `ic_line_update`, `ic_line_warning`.
