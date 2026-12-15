# 10nts Codebase Index & File Catalog

This file acts as the project index. It documents every file created, its purpose, and its primary symbols so you and AI assistants never need to perform blind searches or full scans.

---

## Root Configurations & Agent Memory
- `.env.example`: Environment variables template for database, JWT, Cloudinary, and ports.
- `rough_plan.md`: Original user requirements and architecture notes.
- `.agents/ARCHITECTURE.md`: Core system architecture and engineering rules.
- `.agents/rules/implementation_acknowledgement.md`: Technical acknowledgement and blueprint.
- `.agents/skills/git-commit-workflow/SKILL.md`: Structured phase/session git commit standards.
- `.agents/skills/backend-layered-testing/SKILL.md`: Controller -> Service -> Repository separation & test coverage.
- `.agents/skills/android-core-testing/SKILL.md`: ViewModels, services, and non-UI test standards.
- `.agents/skills/compose-clean-architecture/SKILL.md`: Unidirectional data flow & event-driven UI rules.
- `.agents/skills/compose-previews/SKILL.md`: Mandatory @Preview methods with default mock states.
- `.agents/skills/codebase-index-maintenance/SKILL.md`: Registry update rules avoiding full code scans.
- `.agents/skills/secure-string-management/SKILL.md`: No raw strings or hardcoded URLs/secrets.
- `.agents/skills/code-documentation-standards/SKILL.md`: File headers, KDoc/TSDoc, method/param/flag comments.
- `.agents/skills/workspace-boundary-and-deletion-safety/SKILL.md`: Workspace boundary controls and mandatory BIG CAPITAL deletion confirmation.
- `.agents/skills/test-driven-bugfix-and-feature-dev/SKILL.md`: Test-First TDD methodology for new services and bug fixes.

---

## Backend Modules (`backend/`)
- `backend/package.json`: Dependencies and scripts (Drizzle, Express, Neon, Vitest, TypeScript).
- `backend/tsconfig.json`: TypeScript compiler configuration (ES2022, CommonJS, strict mode).
- `backend/drizzle.config.ts`: Drizzle ORM configuration for PostgreSQL migrations and schema mapping.
- `backend/src/config/env.ts`: Schema-validated environment config with Zod.
- `backend/src/db/schema/index.ts`: PostgreSQL table definitions for users, rooms, tenants, bills, payments, and ledger entries with signed balance support.
- `backend/src/db/index.ts`: Neon serverless database client connection.
- `backend/src/db/create-user.ts`: CLI utility (`npm run user:create -- <email> <password>`) to provision isolated landlord accounts in Neon DB.
- `backend/src/db/migrations/0000_fearless_rachel_grey.sql`: Initial generated SQL migration for full schema.
- `backend/src/db/migrations/0002_easy_jigsaw.sql`: Adds bill number, prev/curr reading dates, previous balance snapshot, and last payment snapshot columns to `bills`.
- `backend/src/middleware/auth.middleware.ts`: Bearer token validation middleware injecting authenticated user into Express request.
- `backend/src/modules/auth/auth.service.ts`: Bcryptjs password hashing and JWT token generator/verifier.
- `backend/src/modules/auth/auth.controller.ts`: Handlers for login, refresh token rotation, and password updates.
- `backend/src/modules/auth/auth.routes.ts`: Routes for `/api/auth` endpoints.
- `backend/src/modules/auth/auth.test.ts`: Unit test suite verifying hashing and token verification.
- `backend/src/modules/auth/isolation.test.ts`: TDD suite verifying strict multi-landlord scoping across dashboard, rooms, and tenants endpoints.
- `backend/src/modules/rooms/rooms.controller.ts`: CRUD controller for rooms with occupancy validation and deletion safeguards.
- `backend/src/modules/rooms/rooms.routes.ts`: Routes for `/api/rooms`.
- `backend/src/modules/tenants/tenants.controller.ts`: Tenant registration, room occupancy binding, and deletion safeguard if unpaid dues exist.
- `backend/src/modules/tenants/tenants.routes.ts`: Routes for `/api/tenants`.
- `backend/src/modules/billing/ledger.util.ts`: Financial ledger calculations for electricity units, total bills, and signed running balances.
- `backend/src/modules/billing/ledger.test.ts`: TDD test suite validating bill calculations, signed balance mutations, and advance adjustments.
- `backend/src/modules/billing/billing.service.ts`: Pure billing calculations for bill-anchored meter re-edits, tear-off card payable summary, bill status transitions, and slip date formatting.
- `backend/src/modules/billing/billing.routes.ts`: Routes for idempotent rent roll, batch meter updates, and monthly summaries.
- `backend/src/modules/billing/billing.controller.ts`: Controllers managing idempotent monthly rent charges and bill-anchored meter updates.
- `backend/src/modules/billing/billing.test.ts`: Unit tests validating billing math, same-month meter re-edits, card payable summary, and bill status transitions.
- `backend/src/modules/payments/payments.controller.ts`: Manual payment entry handler with automatic ledger logging and mobile SMS notification template generation.
- `backend/src/modules/payments/payments.routes.ts`: Routes for `/api/payments`.
- `backend/src/modules/dashboard/dashboard.controller.ts`: Dashboard aggregation controller (room occupancy, total people count, pending vs advance finances, sorted unpaid tenants list, and last 5 transactions).
- `backend/src/modules/dashboard/dashboard.routes.ts`: Routes for `/api/dashboard`.
- `backend/src/modules/export/export.util.ts`: PDFKit and CSV generator for tenant rent roll, ledger history, individual invoices, and 5-cards-per-page A4 tear-off monthly PDF slips.
- `backend/src/modules/export/export.test.ts`: TDD unit tests for CSV stringification, single-invoice PDF, and multi-card tear-off A4 PDF generation.
- `backend/src/modules/export/export.controller.ts`: Endpoints for streaming single-tenant PDF invoices, multi-card tear-off A4 monthly PDF slips, and downloading CSV reports.
- `backend/src/modules/export/export.routes.ts`: Routes for `/api/export`.
- `backend/src/modules/upload/upload.util.ts`: Cloudinary image storage upload adapter with safe data URI fallback.
- `backend/src/modules/upload/upload.routes.ts`: Multipart upload route (`/api/upload`) for tenant profile pictures and Aadhaar documents.
- `backend/src/app.ts`: Express application initialization, CORS, route registration, and `/health` wakeup endpoint.
- `backend/src/app.test.ts`: Sanity & health check test suite.

---

## Android Mobile Client (`android/`)
- `android/settings.gradle.kts`: Gradle settings including `:app` module.
- `android/build.gradle.kts`: Root Gradle build file with Compose & Kotlin plugins.
- `android/gradle/libs.versions.toml`: Version catalog with Koin 4.0, Compose 2025, Retrofit 2.11, OkHttp, and Security Crypto.
- `android/app/build.gradle.kts`: App module build configuration with `buildConfigField("BASE_URL", ...)`.
- `android/app/src/main/AndroidManifest.xml`: Manifest with Internet, Foreground Service (dataSync), and commented direct SEND_SMS permission.
- `android/app/src/main/res/values/strings.xml`: User-facing strings (zero raw string rule) including Emerald & Parchment dialog labels and validation.
- `android/app/src/main/res/values/themes.xml`: XML base theme with Parchment window background and Emerald chrome colors.
- `android/app/src/main/res/values-v31/themes.xml`: Android 12+ cold-launch splash theme matching Emerald & Parchment.
- `android/app/src/main/res/drawable/ic_launcher_background.xml`: Adaptive launcher icon Emerald gradient background.
- `android/app/src/main/res/drawable/ic_launcher_foreground.xml`: Adaptive launcher icon Parchment & Gold-Sand building emblem.
- `android/app/src/main/res/drawable/ic_app_logo.xml`: Branded 10nts rounded vector badge used in Splash and Login screens.
- `android/app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml`: Adaptive launcher icon configuration.
- `android/app/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml`: Round adaptive launcher icon configuration.
- `android/app/src/main/java/com/tenants/app/presentation/theme/Color.kt`: Full Emerald & Parchment palette matching DESIGN.md.
- `android/app/src/main/java/com/tenants/app/presentation/theme/Type.kt`: Roboto Flex typography scales.
- `android/app/src/main/java/com/tenants/app/presentation/theme/Theme.kt`: Complete Material 3 LightColorScheme (including surfaceContainer* and tonal slots) and standardized `emeraldOutlinedTextFieldColors`.
- `android/app/src/main/java/com/tenants/app/data/local/TokenManager.kt`: EncryptedSharedPreferences for AES-256 JWT persistence.
- `android/app/src/main/java/com/tenants/app/data/local/DataSyncBus.kt`: Shared Kotlin Flow event bus for reactive cross-module data synchronization (ROOMS, TENANTS, DASHBOARD, ALL).
- `android/app/src/main/java/com/tenants/app/data/remote/model/ApiModels.kt`: DTOs for Auth, Dashboard, Rooms, Tenants, Payments, and strongly typed requests (`CreateRoomRequest`, `CreateTenantRequest`, `parseApiError`).
- `android/app/src/main/java/com/tenants/app/data/remote/TenantsApiService.kt`: Retrofit client definition using typed DTO requests.
- `android/app/src/main/java/com/tenants/app/data/remote/TokenAuthenticator.kt`: Silent JWT token rotation with 60s timeout for Render cold-starts.
- `android/app/src/main/java/com/tenants/app/service/ServerWakeupForegroundService.kt`: Render sleep recovery foreground service with smart lifecycle notification suppression.
- `android/app/src/main/java/com/tenants/app/utils/SmsSender.kt`: Dual-mode SMS abstraction (Interactive Intent default vs commented Direct SIM).
- `android/app/src/main/java/com/tenants/app/di/AppModule.kt`: Koin DI module with cold-start network timeout interceptor.
- `android/app/src/main/java/com/tenants/app/TenantsApplication.kt`: Application class initializing Koin.
- `android/app/src/main/java/com/tenants/app/MainActivity.kt`: Main host activity with authentication session guard, conditional navigation bar, and routing to Login, Dashboard, Rooms, Tenants, and Payments.
- `android/app/src/main/java/com/tenants/app/presentation/auth/AuthViewModel.kt`: Manages landlord login state, email/password validation, and token persistence in TokenManager.
- `android/app/src/main/java/com/tenants/app/presentation/auth/LoginScreen.kt`: Jetpack Compose UI for landlord sign in with show/hide password toggle and standalone `@Preview`.
- `android/app/src/test/java/com/tenants/app/presentation/auth/AuthViewModelTest.kt`: Unit test suite testing login success, token persistence, error handling, and logout.
- `android/app/src/main/java/com/tenants/app/presentation/splash/SplashScreen.kt`: Animated launch splash screen with spring emblem entrance, concentric pulse rings, progress bar, and `@Preview`.
- `android/app/src/main/java/com/tenants/app/presentation/components/ConfirmationDialog.kt`: Reusable Material 3 confirmation dialog styled in Emerald & Parchment tokens with preview.
- `android/app/src/main/java/com/tenants/app/presentation/components/TenantsSnackbar.kt`: Unified Emerald & Parchment snackbar host replacing native system Toasts.
- `android/app/src/main/java/com/tenants/app/presentation/dashboard/DashboardViewModel.kt`: Property metrics state management.
- `android/app/src/main/java/com/tenants/app/presentation/dashboard/DashboardScreen.kt`: Jetpack Compose UI for occupancy, finances, sorted unpaid list, recent transactions with `@Preview`.
- `android/app/src/main/java/com/tenants/app/presentation/rooms/RoomsViewModel.kt`: Rooms state management with typed requests, error/success feedback, and occupancy validation.
- `android/app/src/main/java/com/tenants/app/presentation/rooms/RoomsScreen.kt`: Rooms listing, Emerald & Parchment Add/Edit dialogs with input validation, snackbar feedback, and `@Preview`.
- `android/app/src/main/java/com/tenants/app/presentation/tenants/TenantsViewModel.kt`: Tenant state management with typed requests, error/success feedback, room allocation, and multipart photo & Aadhaar upload support.
- `android/app/src/main/java/com/tenants/app/presentation/tenants/TenantsScreen.kt`: Tenant listing with avatar thumbnails, Emerald & Parchment Add/Edit dialogs with modern Photo & Aadhaar attachment pickers, room selector, and `@Preview`.
- `android/app/src/main/java/com/tenants/app/presentation/tenants/TenantDetailsViewModel.kt`: Tenant profile details, `getTenantById` integration with recent 10 ledger entries, reactive DataSyncBus sync, pull-to-refresh, and PDF download state management.
- `android/app/src/main/java/com/tenants/app/presentation/tenants/AddTenantScreen.kt`: Dedicated full-screen route for registering new tenants with Aadhaar & photo picker.
- `android/app/src/main/java/com/tenants/app/presentation/billing/MeterBillingScreen.kt`: Screen for batch room meter updates, monthly rent roll charging, CSV download, and tear-off PDF slips export with `@Preview`.
- `android/app/src/main/java/com/tenants/app/presentation/billing/MeterBillingViewModel.kt`: ViewModel managing batch electricity updates, rent roll generation, CSV download, and PDF slips export.
- `android/app/src/test/java/com/tenants/app/presentation/billing/MeterBillingViewModelTest.kt`: Unit tests for billing summary load, live meter preview, validation, batch save, rent roll, and PDF slips export.
- `android/app/src/main/java/com/tenants/app/presentation/tenants/TenantDetailsScreen.kt`: Jetpack Compose UI for tenant details, profile avatar with Coil, clickable Aadhaar/ID document preview dialog, recent ledger breakdown list (charges, payments, adjustments), and 1-tap "Download / Share PDF Invoice" button with `@Preview`.
- `android/app/src/main/java/com/tenants/app/utils/PdfDownloadHelper.kt`: FileProvider caching and Android share/view intent launcher for PDF invoice statements.
- `android/app/src/main/res/xml/file_paths.xml`: FileProvider cache path mapping for invoice sharing.
- `android/app/src/test/java/com/tenants/app/presentation/tenants/TenantDetailsViewModelTest.kt`: Unit test suite testing details loading, ledger entries inspection, fallback logic, pull-to-refresh, and PDF stream caching/sharing dispatch.
- `android/app/src/main/java/com/tenants/app/presentation/payments/PaymentViewModel.kt`: Payment entry state, tenant search filtering, and receipt generation.
- `android/app/src/main/java/com/tenants/app/presentation/payments/PaymentScreen.kt`: Payment form, searchable tenant dropdown, quick stats, and post-payment SMS receipt prompt with `@Preview`.
- `android/app/src/test/java/com/tenants/app/presentation/payments/PaymentViewModelTest.kt`: Unit tests for tenant selection auto-population and search filtering.
- `android/app/src/main/java/com/tenants/app/presentation/transactions/TransactionsViewModel.kt`: Payment history state management with mode filters, search query, pull-to-refresh, and reactive DataSyncBus sync.
- `android/app/src/main/java/com/tenants/app/presentation/transactions/TransactionsScreen.kt`: Jetpack Compose UI for all transaction records, filter chips, search bar, summary stats, and stand-alone `@Preview`.
- `android/app/src/test/java/com/tenants/app/presentation/transactions/TransactionsViewModelTest.kt`: Unit tests for initial payment load, payment mode filtering, and search matching.
- `android/app/src/test/java/com/tenants/app/service/ServerWakeupServiceTest.kt`: Non-UI unit tests for lifecycle state detection and SMS formatting.
