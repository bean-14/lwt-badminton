# LWT Badminton Course Booking · Web Frontend

Vue 3 + Vite + TypeScript + Element Plus + Pinia (based on [pure-admin-thin](https://github.com/pure-admin/pure-admin-thin)).

**English** | [中文](./README.md)

This is the Web frontend for the LWT badminton course booking system: student, coach and admin portals plus a notification center (native STOMP WebSocket `/ws-native`).

For setup, environment variables, deployment / reverse-proxy configuration (including `/api` and `/uploads`), session handling, static role permissions (`hasPerms`), paginated notifications / unread count, avatar upload, error mapping and known limitations, see the Chinese [README.md](./README.md) (authoritative and kept in sync with the code).

**Mobile (≤ 768px, 2026-12-28)**: `src/style/mobile.scss` (imported after Tailwind / Element Plus in `main.ts`) tightens spacing, stacks filters and dialogs, makes the recharge page and welcome cards wrap at 2 columns, hides pagination extras, and lets wide tables scroll horizontally (fixed operation columns were removed from 10 views). See README.md §4.1 and `review/mobile-2026-12-28/` in the repository root; verified by `scripts/ui-mobile-smoke.mjs` (67 checks at 390×844) plus a 360 px overflow audit.
