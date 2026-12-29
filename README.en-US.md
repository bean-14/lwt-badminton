# LWT Badminton Course Booking · Web Frontend

Vue 3 + Vite + TypeScript + Element Plus + Pinia (based on [pure-admin-thin](https://github.com/pure-admin/pure-admin-thin)).

**English** | [中文](./README.md)

This is the Web frontend for the LWT badminton course booking system: student, coach and admin portals plus a notification center (native STOMP WebSocket `/ws-native`).

For setup, environment variables, deployment / reverse-proxy configuration (including `/api` and `/uploads`), session handling, static role permissions (`hasPerms`), paginated notifications / unread count, avatar upload, error mapping and known limitations, see the Chinese [README.md](./README.md) (authoritative and kept in sync with the code).

**Mobile (≤ 768px, 2026-12-28)**: `src/style/mobile.scss` (imported after Tailwind / Element Plus in `main.ts`) tightens spacing, stacks filters and dialogs, makes the recharge page and welcome cards wrap at 2 columns, hides pagination extras, and lets wide tables scroll horizontally (fixed operation columns were removed from 10 views). See README.md §4.1 and `review/mobile-2026-12-28/` in the repository root; verified by `scripts/ui-mobile-smoke.mjs` (68 checks at 390×844 after the export button was added; 67 before) plus a 360 px overflow audit.

**Two class-report exports (2026-12-29)**: the admin dashboard now has two actions (permission `admin:report:export`), both following the current date filter and `completed`-only statistics: **导出上课明细** (`type=detail`, one sheet: date, venue, class time, student, coach — one row per student per class) and **导出趋势汇总** (`type=summary`, eight sheets: trend overview, weekly, monthly, quarterly and daily summaries, venue/coach/student summaries; zero-filled periods, cumulative counts and period-over-period change). `type=all` still returns the previous 5-sheet full report for API compatibility. Implemented with Apache POI 5.2.5; JSON error blobs are surfaced as Chinese messages instead of being downloaded as `.xlsx`. See README.md §4.2 / API.md §4.8; verified by `scripts/export-smoke.mjs` (28 checks), `ClassReportExcelWriterTest` (9 tests), headless-Edge download of both buttons and openpyxl inspection; samples in root `review/export-2026-12-29/`.

**Trend summary options in Web (2026-12-29)**: the admin dashboard now shows a “上课趋势汇总” card at the top with **按周 / 按月 / 按季** radio buttons (`GET /admin/stats/trend?granularity=week|month|quarter`, permission `admin:dashboard:view`), a bar+line ECharts trend chart, KPI summary and a detail table (period, range, classes, students, coaches, venues, minutes, cumulative, change). It shares `ClassTrendCalculator` with the Excel trend export, which now has 8 sheets (overview, weekly, monthly, quarterly, daily, venue/coach/student summaries; `type=summary` always includes all four trend periods). See README.md §4.3 / API.md §4.9; verified by `scripts/trend-smoke.mjs` (45 checks), UI smoke 54/54, mobile smoke 69/69 and screenshots in `review/trend-2026-12-29/`.
