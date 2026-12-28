# LWT Badminton Course Booking · Web Frontend

Vue 3 + Vite + TypeScript + Element Plus + Pinia (based on [pure-admin-thin](https://github.com/pure-admin/pure-admin-thin)).

**English** | [中文](./README.md)

This is the Web frontend for the LWT badminton course booking system: student, coach and admin portals plus a notification center (native STOMP WebSocket `/ws-native`).

For setup, environment variables, deployment / reverse-proxy configuration (including `/api` and `/uploads`), session handling, static role permissions (`hasPerms`), paginated notifications / unread count, avatar upload, error mapping and known limitations, see the Chinese [README.md](./README.md) (authoritative and kept in sync with the code).

**Mobile (≤ 768px, 2026-12-28)**: `src/style/mobile.scss` (imported after Tailwind / Element Plus in `main.ts`) tightens spacing, stacks filters and dialogs, makes the recharge page and welcome cards wrap at 2 columns, hides pagination extras, and lets wide tables scroll horizontally (fixed operation columns were removed from 10 views). See README.md §4.1 and `review/mobile-2026-12-28/` in the repository root; verified by `scripts/ui-mobile-smoke.mjs` (68 checks at 390×844 after the export button was added; 67 before) plus a 360 px overflow audit.

**Class report export (2026-12-28)**: the admin dashboard has an “导出 Excel 报表” action (permission `admin:report:export`) which downloads a 5-sheet `.xlsx` (overview, venue usage, coach classes, student classes, completed-class details) matching the current date filter and the `completed`-only statistics. Implemented with Apache POI 5.2.5; errors returned as JSON blobs are surfaced as Chinese messages instead of being downloaded as `.xlsx`. See README.md §4.2 / API.md §4.8; verified by `scripts/export-smoke.mjs`, `ClassReportExcelWriterTest`, a headless-Edge download test and openpyxl inspection.
