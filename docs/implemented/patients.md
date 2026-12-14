# Patients, documents and forms (area 06, M4)

## PAT-01 · Patient models

Built 2026-11-04. Spec 06 §8. No screen.

- **Models** (`data/model/PatientModels.kt`): `Patient` as `/patients` answers it (checked against a dev row:
  id, name, phone and `phones[]`, birth date, language, photo, chronic disease, account, the location parts, time zone,
  SMS reminder, gender, blood group, allergies, `clinicalStatus`, `atRisk`, `followUpRequired`); `PatientAppointment`
  (`/patients/{id}/appointments`), `ProphylaxisSetting`. The inline `documents` are left to DOCS-01.
- **One place for display rules** (06 §8 Fix): `displayId` "P-00018", `age(today)` in whole years on an injected date
  (the practice date), `status` (`PatientStatus` Active / AtRisk / FollowUp / Unknown: a new value never crashes),
  `allPhones` (`phones[]`, trimmed, once each; the single `phone` only when the list has nothing usable), `smsHours`
  (1 or 24, anything else 24, even a value that isn't a number), `formattedLocation` (street, city, district, region
  as flow 06/05 orders them; else the legacy `address`). A birth date after today gives no age.
- **Not here:** the inline `documents` (DOCS-01 reads them from their own endpoint).
- **Tests:** `PatientModelsTest` (3: + a stale single phone, the location order, a future birth, non-numeric SMS hours; a dev row with display id, age either side of the birthday, status, phones and
  location; lenient fields: a string id, a single phone, odd SMS hours, an unknown status, a bad date, a missing name).

## PAT-02 · Patients repository

Built 2026-11-04. Spec 06 §6–7. No screen.

- **Directory** (`data/patients/PatientsRepository.kt`): one `patients` flow for every screen. `GET /patients?page=&
  size=100&sort=fullName,asc`, a plain list (dev) or a Spring page, until the last page (at most 200, logged), rows
  without an id dropped, each patient once. Reads are numbered: a read older than a create, an update or a sign-out
  is dropped, so it can't remove a new patient or bring back a signed-out doctor's list. `refreshIfStale()` reads again only after 60 s (Flutter refetched every page on every tab
  switch); `refresh()` for pull-to-refresh. Cleared on sign-out.
- **One patient:** `patient(id, clinicId?)` returns an error with its status and request id (Flutter's provider turned
  every error into null), and the directory takes the fresh copy; `create` / `update` (`PatientRequest`: null left out,
  `""` clears) do the same.
- **The rest:** `appointments(id)` (rows read one by one), `createAccount(id)` (`{username, oneTimePassword}`),
  `sendTestSms(id)` (403 / 503 come back as such for the caller to name), `prophylaxis(patientId, clinicId)` (an empty
  answer is "no setting", not an error) and `saveProphylaxis`, and the booking list `forAssignment()` (a list or a page,
  sorted, once each). Endpoints checked against dev's OpenAPI and real reads (`/patients`, `/appointments`).
- **Backend note corrected:** `sort=fullName,asc` works on both lists; only `name,asc` fails. BE-33 now asks only for
  search.
- **Demo:** four patients in memory (one at risk), create and edit kept, appointments empty, a demo account, the test
  SMS answered, no prophylaxis setting.
- **Tests:** `PatientsRepositoryTest` (5: + a Spring page and a held read across a create; two pages with a row without an id and a repeat; the TTL; a 404 with its
  request id and a created patient joining the directory with the exact body; prophylaxis empty and set, the booking
  list as a page), `DemoBackendTest` (+1).

## PAT-03 · Patients directory

Built 2026-11-04. Flow `06/01-patients-list.md`; spec 06 §1.2–1.5. The doctor's Patients tab (clinic staff keep their
own shell). Phone layout only: the tablet list + detail panes are not built (phone/tablet app; the detail is a pushed
screen, PAT-05).

- **Screen** (`ui/patients/PatientsScreen.kt`): "Patients" with the count badge ("5 patients", plural rules), the search
  field (with its clear button), the status filter (sheet: All statuses / Active / At risk / Follow-up; the icon turns
  primary while one is set), New patient (shown once PAT-04 wires the sheet: no dead button), All patients / Favorites /
  Follow-ups, the name order chip (A–Z / Z–A), the rows, and "Showing 1 to 10 of 47 patients" with ‹ › and up to five
  page numbers. Pull to refresh; clear of the tab bar.
- **Rows:** the avatar (photo or the brand fallback, the project rule; the flow's initials are not used), the name or
  "Patient", "36, Female · +998 90 …" with the parts left out when unknown (no "—" line), the status pill (Active teal,
  At risk amber, Follow-up info blue; an unknown status counts as Active), chevron. Tap pushes the patient route (a
  placeholder until PAT-05).
- **Search:** 300 ms after typing stops, over name, raw id, display id ("P-00007") and phone digits (3 or more, so
  "90 123" finds "+998 (90) 123-45-67"; Flutter compared the stored string). Any change of search, segment, filter or
  order starts again on page 1 (Flutter kept the page on sort); opening a sheet or closing an error keeps the page, a
  shrinking list keeps it in range, and a new page scrolls to the top. Phone digits are compared only for number-like
  queries, so "Alice 123" doesn't match phones.
- **Data:** the shared directory (PAT-02), read on open only when older than 60 s; pull and Retry read again. Ages on the
  practice date. A first read that fails shows the error with Retry; a failed refresh keeps the list with the error
  above it.
- **Dropped (PAT-03):** "Recent" (Flutter's was the last 20 by name, not recency) and "Recent activity" sort (document
  dates only).
- **Favourites:** kept on the phone per doctor (`FavoritesStorage`), loaded when the signed-in doctor arrives (also the
  practice date for ages); the star itself is on the patient detail (PAT-05). The segments and the pager wrap on narrow
  screens; Previous / Next show only where they lead.
- **Not built:** the tablet two-pane layout, the chronic-disease warning on open (PAT-05), deep-link selection and the
  clinic-roster back row (later tickets).
- **Verified on the emulator against dev (2026-11-04):** the five dev patients with age, gender, phone and status;
  "malika" narrowed to Malika Tursunova.
- **Tests:** `PatientsViewModelTest` (6: + page kept in range and through a sheet, words not matching phones; ten per page and page resets, both orders; debounced search over name, display
  id and phone digits; follow-ups, the status filter with unknown as Active, clear filters; favourites across screens and
  no second read while fresh; a failed first read), `PatientsScreenshotTest` (2: `Patients_list`, `Patients_empty`).

## PAT-04 · Create patient

Built 2026-11-04. Flow `06/02-add-patient.md`; spec 06 §1.6. One sheet for every caller (Flutter had two with
different fields): the directory's New patient (the new patient then opens) and the booking picker's New patient
(the new patient comes back picked); Home and the clinic will use the same.

- **Sheet** (`ui/patients/CreatePatient.kt`): Full Name * (required; "Full name is required" after the first try),
  phone rows (one at least; remove on each when there are several; Add phone number), Email, Address, Language (ten),
  Gender (Not specified / Male / Female / Other), Blood group (Not specified / A+ … O−), Allergies, Birth date (the
  registration date picker: 1900 to today, "dd.MM.yyyy"). Create Patient stays off while the name is empty.
- **Request** (`POST /patients`): name trimmed; phones normalised to E.164 with the Uzbek default (`PhoneE164`), once
  each, `phone` too when exactly one; blank fields left out; `chronicDisease` "" (set later in Medical info).
- **Language decision (2026-11-04, mine, to confirm):** stored as a code ("uz", "ru", "en", "de", "kaa", "kk", "ky",
  "tg", "tk", "ar"), as the patient app and dev's seed store it; Flutter's doctor app sent English words ("uzbek").
  `PatientLanguage.of` reads both.
- **Saving:** the sheet stays open and locked with the button's spinner (Flutter closed it first and lost the input on
  an error). 409 → "A patient with this phone number already exists." under the phones (the server's text is never
  shown); 400 → "Couldn't create the patient. Check the details."; other failures → the mapped message with the request
  id. Success → "Patient created" on both paths (set after the caller opens the new patient, since opening a screen
  clears success notices).
- **Closing** (×, scrim, drag, Back) with anything typed asks "Discard changes?"; never while saving. A drag or scrim
  tap can't hide it then: the shared `ProfileSheet` gained `confirmHide`, asked before the sheet hides (other sheets
  keep hiding as before). A picked birth date can be cleared.
- **Not built:** "Open existing patient" on a duplicate (the backend doesn't return the id), the E.164 preview line,
  contacts import.
- **Verified on the emulator (demo data, 2026-11-04):** "Demo New" with "901112233" was created, opened, and listed
  with +998901112233. Not created on dev: there is no way to delete a test patient there.
- **Tests:** `CreatePatientViewModelTest` (4: the exact request with E.164 phones once each, a language code and blank
  fields left out; no name / a bad phone / a bad email send nothing; a 409 keeps the sheet with the phone marked and a
  400 says check the details; closing asks only with input, and language codes and words both read),
  `PatientsScreenshotTest` (+1: `Patients_create`).

## PAT-05 · Patient detail

Built 2026-11-04. Flow `06/03-patient-detail.md` (and the chronic warning of `06/04`); spec 06 §2.1–2.3, §1.7. Board
`DaPatients`, screen `patDetail` (header, stats, record tabs, Overview's Clinical summary, Patient App Access and SMS
appointment reminders). Phone layout: a pushed screen from the directory (`ShellRoute.Patient(id)`, ids only).

- **Screen** (`ui/patients/PatientDetail.kt`): back (no title: the header names the patient), avatar, name (or
  "Patient", two lines at most), the status pill ("Active patient" / At risk / Follow-up), "AI risk detected" when
  `atRisk`, the chronic disease as a red pill, "Last visit: 21 October 2026" or "No recent visit", the star. Six tiles
  two per row (Age, Gender, Phone, Birth date dd.MM.yyyy, Patient ID, Language in the app's language; "—" when
  unknown). The six record tabs (Overview, Medical info, Appointments, Documents, Forms, Activity: the flow's renames);
  only Overview is built, the others say "This part of the record is on its way." until their tickets. Pull to
  refresh; the tabs stay pinned under the app bar while the record scrolls.
- **Data:** the directory's copy shows at once, then a fresh read (a 404 shows "Patient not found" with Back, any other
  failure "Couldn't load this patient." with Retry and the request id; with a patient shown, a failed refresh is a
  banner, but a 404 still leaves: the patient was deleted elsewhere). **Last visit** is the last COMPLETED appointment up to now, on the practice date (Flutter used the newest
  document's date); a failed appointments read leaves "No recent visit".
- **Favourites:** one `FavoritesRepository` (flow per doctor, kept on the phone) shared with the directory, so a star
  on the detail shows in Favorites at once (checked on the emulator).
- **Overview:** Clinical summary (chronic disease and allergies in red when set; "None", "No known allergies", "Not
  specified"); Patient App Access ("Account active" + username, or "No account yet" + Create Patient Account → the
  login in a sheet only Done closes, each value copyable, "shown only once"; the account flag comes from a fresh read;
  409 says the patient already has one); SMS appointment reminders only when the doctor's profile allows SMS: the
  switch and the timing (24 h / 1 h) save at once with only that field, roll back on failure, one save at a time;
  without a phone the warning shows and nothing is sent; Send test SMS names 403 (not on your plan) and 503 (service
  down).
- **Chronic-disease warning:** once per patient per session (Flutter showed it on every selection), cleared on sign-out.
- **Quick actions** came with CHAT-07 (see chat.md).
- **Not built here:** the ⋮ sheet and "AI summary" (they open booking from the detail, chat, upload,
  forms, briefing and partners, which come with PAT-07, CHAT, DOCS, FORM, AI and CARE tickets; no dead buttons), the AI
  copilot card and the clinical timeline (AI tickets), Recent activity (the activity ticket), the tablet two-pane
  (same call as CAL-5), deep links to a tab (PUSH-03).
- **Tests:** `PatientDetailViewModelTest` (7: last visit on the practice date and one warning per session; the shared
  star; 404 (also over a directory copy) vs failure with request id; SMS save with the exact body and rollback; no phone sends nothing; test-SMS
  403/503; the account shown once and 409), `PatientsViewModelTest` on the shared favourites; screenshots
  `PatientDetail_overview`, `PatientDetail_sparse`, `PatientDetail_notFound`. Checked against dev on the emulator
  (read only; the star set and cleared).

## PAT-06 · Medical info

Built 2026-11-04. Flow `06/05-edit-patient-medical-info.md`; spec 06 §2.4. Board `DaPatients`, `patDetail` Medical info
(General Information with "Edit details", phones, chronic disease with its note, gender and blood group side by side
on the board, stacked here on a phone, allergies with Save).

- **Tab** (`ui/patients/PatientMedical.kt`): read-only rows (Patient ID as P-00042, birth date, email, the address as
  "Street, City, District, Region" or the legacy address, language; empty rows left out), then the fields kept here.
  **Dropdowns save at once** (chronic disease, gender, blood group; "None" / "Not specified" send "" to clear, checked
  on dev); **phones and allergies save with their button** (allergies also on the keyboard's Done; Flutter lost
  allergy text left without Done). Only the changed field is sent, so another field edited elsewhere isn't
  overwritten. One save at a time: every input is locked under a thin bar; a failure rolls the value back with
  "Failed to update" and the request id.
- **Phones:** the whole list in E.164, once each (the backend sets `phone` from `phones`, checked on dev); a bad row is
  marked, a phone another patient has (409) keeps the typing and says so; saving with no phone left asks first ("SMS
  reminders stop"), here and in Edit details. A save answered 404 shows "Patient not found" (deleted elsewhere).
- **Chronic disease:** the 22 conditions in the app's language (`ChronicDisease`, the English name stays on the wire);
  a stored value outside the list shows as written until changed (Flutter couldn't show it); "A warning will be shown
  when opening this patient." under a set condition. The header, summary and warning dialog use the same labels now.
- **Leaving with typed phones or allergies** (another tab, Back, the system back) asks "Discard changes?". A pull to
  refresh keeps the typing.
- **Edit details** (the board's button; flow §12 "no way to edit name, email…"): the create sheet (PAT-04), filled,
  titled "Edit details", Save enabled once something changed, sending only the changed fields as a PATCH (a cleared
  text as ""); "Patient details saved". Typing left in the tab survives unless the sheet changed that field; a 404
  there shows "Patient not found" too. A birth date can be changed but not cleared there (a PATCH keeps a null).
  Address edits the legacy one-line address; the structured location parts aren't edited in the app (as before).
- **Prophylaxis card:** built with CLINIC-06 (see clinic.md): only a patient opened from a clinic's workspace has it.
- **Tests:** `PatientDetailViewModelTest` (+4: dropdown saves with clearing and rollback; a 404 on save; phones: bad row, 409, saved
  list, last-phone question; the discard guard on tab and back, allergies save and rollback, Edit details over drafts),
  `CreatePatientViewModelTest` (+3: edit filled, only changes sent as PATCH; removing every phone asks; a 404 hands back); screenshots `PatientDetail_medical`, `Patients_edit`. Checked on the emulator
  against dev (read only in the app; the clearing and phone rules checked with direct requests, restored).

## PAT-07 · Appointments and Activity

Built 2026-11-04. Flows `06/03` §3.6 (Appointments), `06/11-patient-activity-timeline.md`, `06/04` (Make appointment);
spec 06 §2.5, §2.8. Board `DaPatients`, `patDetail` Appointments ("Appointment history" + New appointment, cards) and
Activity (month groups), Overview's Recent activity.

- **Visits** (`PatientDetailViewModel`): `GET /patients/{id}/appointments` once per open (and on pull, Retry), on the
  practice clock (Flutter used the phone's time, 06 §2.5), newest first. "Last visit" comes from the same list. A
  failed read shows "Couldn't load the appointments." with the request id and Retry in the tabs and Recent activity,
  and "No recent visit" in the header (Flutter printed the raw error).
- **Appointments tab** (`ui/patients/PatientVisits.kt`): "4 November 2026 · 09:00–09:30", "reason · place" (Video
  Call, the location's name, or In Clinic), the calendar's status pill (every status, NO_SHOW too; an unknown one as
  sent). Empty: "No appointments with you yet." Rows aren't tappable yet: the appointment panel needs a calendar
  entry, and the visit details screen comes with folder 05 (APPT tickets).
- **Activity tab and Recent activity** (latest six, "View full history"; the empty hint promises visits only, "Visits
  will appear here.", until documents and forms join the feed: UIT B48, 2026-12-03): visits as events (Visit completed /
  cancelled / No-show / in progress / requested / Upcoming visit, the board's tints), Today / Yesterday / the date,
  grouped by month in the tab; upcoming visits (ahead and still booked: confirmed, requested, awaiting payment, in
  progress) aren't history: apart under "Upcoming" (soonest first) in
  the tab, left out of Recent activity. Any status other than the known ones is a neutral "Visit" naming its status
  (Awaiting payment, Expired and Payment failed now have labels in the shared status pill, the calendar's too), never "upcoming". Both
  tabs are lazy rows (100+ visits, flow 06/03 §8). Documents, forms, tasks and partnerships join with DOCS-04, FORM-05, TASK and CARE
  (never by sniffing titles, flow §8); the filter chips come then too.
- **New appointment** (`ui/calendar/SlotPicker.kt`): a sheet with the month (shaded like the calendar, past days
  closed) and the picked day's future free slots (re-checked every 30 s and at Next) (two places at one time stay two chips, named), then Next opens
  CAL-7's booking screen with this patient already chosen (still changeable; leaving untouched doesn't ask to
  discard). One booking screen for both paths
  instead of Flutter's second dialog; the visit list refreshes on return. Checked on the emulator against dev up to
  the booking screen (nothing booked).
- **Not built:** quick actions and the ⋮ sheet (still waiting for chat, upload and forms), tapping a visit.
- **Tests:** `PatientDetailViewModelTest` (+1, and visits on the practice clock newest first in the first test: a
  failed read with Retry), `SlotPickViewModelTest` (4: today's past slots hidden and past days closed; a slot booked
  elsewhere leaves with its selection; a failed day; a slot starting while open), `BookingViewModelTest` (+1: a chosen patient, not a change); screenshots
  `PatientDetail_appointments`, `PatientDetail_activity`, `Patients_slotPick`, and Overview with Recent activity.

## DOCS-01 · Document models and repository

Built 2026-11-04. Spec 06 §4.1, §4.3–4.6, §2.10 (download). No screen (DOCS-04 lists, DOCS-05 views, DOCS-03 uploads).

- **Models** (`data/model/DocumentModels.kt`): `PatientDocument` as dev answers `GET /patients/{id}/documents`
  (id, title, date, url, canView, creatorLabel, creatorType, category, isSharedWithTeam, uploadedByPatient,
  appointmentId; checked against dev's OpenAPI and a real read). A missing or bad date is null (Flutter turned it into
  "now"); `locked` = not `canView`. `DocumentCategory`: the 27 codes, 22 medical results (shared with every doctor)
  and 4 private, plus `FORM_025_2`, which the upload sheet won't offer but which now gets a label (Flutter showed form
  documents without a chip); `lab` for the activity feed (by category only, never by title). Labels in the app's
  language: `ui/documents/DocumentLabels.kt` (the `documentCategory_*` keys).
- **Download** (`DocumentFile`): always through `/download` (never the list's `url`); the name from
  `Content-Disposition` (RFC 5987 `filename*=UTF-8''…` first, so Cyrillic names survive, then quoted or bare
  `filename`, quotes and a language tag respected); the type from the first bytes (JPEG, PNG, GIF, WebP, PDF), then the content type, then the extension;
  anything else stays a binary the viewer won't try to draw as a PDF (Flutter did).
- **Repository** (`data/documents/DocumentsRepository.kt`): `list` (one bad row never drops the rest), `download`,
  `requestAccess` (`POST …/request-access` with `{}`), each in a clinic's scope when given. **Dev fact:** downloading
  a locked document answers **404 with an empty body**, not 403; it comes back as `NotFound`, which DOCS-04/05 show as
  "locked, request access".
- **Demo:** a shared blood test that downloads as a real one-page PDF (valid cross-reference table, for the viewer) and
  the patient's locked ECG (404); request access succeeds.
- **Tests:** `DocumentModelsTest` (3: categories, file names in every form, type order), `DocumentsRepositoryTest` (3:
  lenient list with the clinic, a Cyrillic RFC 5987 name and a JPEG behind an octet-stream type, the locked 404;
  request access), `DemoBackendTest` (+1).

## DOCS-02 · Pickers and photos to PDF

Built 2026-11-04. Spec 06 §4.2, §9. No screen (DOCS-03 uses it); a "Photos to PDF" check on the debug Spikes screen.

- **Already there (CORE-07, PROF):** the PDF picker (`rememberDocumentPickerLauncher`, PDF only), the photo library and
  camera launchers (`rememberImagePickerLauncher`, `rememberCameraLauncher`: upright JPEG, quality 85, at most
  1600 px, so the "compressJpeg" step of the plan is done by the pickers), and `FileSaver`. Nothing duplicated.
- **New: `utils/imagesToPdf`** (multi-page scan): each JPEG on its own A4 page, fitted inside a 24 pt margin and
  centred. **One shared writer instead of the planned `PdfDocument` / `UIGraphicsPDFRenderer`:** it puts each JPEG in as
  it is (`/DCTDecode`), so a page weighs what its photo does. Measured on the emulator: Android's `PdfDocument` stored
  two small images as 2.7 MB; two camera photos through the shared writer are 48 KB and render in the PDF view. Only an
  8-bit baseline, extended or progressive JPEG with 1 or 3 channels, complete and ending with its end marker, is
  embedded; anything else (a cut-off photo, lossless or 12-bit JPEG, CMYK, not a JPEG) is skipped; none left is null. Flutter embedded camera photos at quality 85 the same way.
- **Tests:** `ImagesToPdfTest` (5: the JPEG frame header after other segments and what can't be embedded; pages with
  the image bytes unchanged and others skipped; the cross-reference offsets point at every object; tall and wide
  photos fit the page). Checked on the emulator: two camera photos → a 2-page PDF shown by `PdfView`.

## DOCS-05 · Document viewer

Built 2026-11-04. Flow `06/08-document-viewer.md`; spec 06 §2.10. Not in the boards as a screen (the board's Documents
tab opens one); built in the existing style. Route `ShellRoute.Document(patientId, documentId, title, clinicId)`,
opened from the Documents tab (DOCS-04).

- **Screen** (`ui/documents/DocumentViewer.kt`): back and the title; a page-shaped skeleton while downloading; then by
  type (DOCS-01's sniffing): **images** pinch-zoom 1–4×, pan once zoomed, double tap 2×, fitted on open; **PDFs** in
  the existing `PdfView` (Android `PdfRenderer`, iOS PDFKit) inside the same zoom; **anything else** (DOCX, unknown
  bytes) "This file type can't be previewed." with Save to device (Flutter fed it to the PDF view and failed
  silently); a PDF the renderer can't open says so, with Save too.
- **States:** 403 "You don't have access to this document." with Request access (then back with "Request sent");
  404 "This document is no longer available." with Back (dev answers 404 for a locked document too, see DOCS-01);
  any other failure, or an empty answer, "Could not load document" with Retry and the request id.
- **Save to device** (`FileSaver`, Downloads on Android): from the header's ⋮ tray once the file is here (a preview
  too, the appointment summary PDF included: UIT B67), and on the can't-preview state; the server's file name, else
  the title with the type's extension; "Saved to your device" or "Couldn't save the file.". The file stays in memory otherwise; nothing about
  it is logged.
- **Zoom** (`ui/widgets/Zoomable.kt`): two fingers zoom, one finger is left to the content at 1× (so PDF pages still
  scroll) and pans once zoomed.
- **Not built:** Share, Print, a page indicator, "Document info", the password-protected PDF message (the renderer's
  failure is the generic one), downsampling huge images (uploads from the app are at most 1600 px).
- **Leaving** releases the file and cancels a running download or request, so the shell (which keeps the
  ViewModel) holds no document and reopening starts afresh.
- **Tests:** `DocumentViewerViewModelTest` (5: a PDF typed by bytes; 403 / 404 / failure with request id / empty;
  request access, then reopening; a failed save; late answers after leaving), screenshots `DocumentViewer_loading`, `_noAccess`, `_cantPreview`.

## DOCS-04 · Documents tab

Built 2026-11-04. Flow `06/06-patient-documents.md`; spec 06 §2.6, §4.6. Board `DaPatients`, `patDetail` Documents
("Document History", search, the cards). The record's Documents tab.

- **Tab** (`ui/documents/PatientDocuments.kt`, rows in the record's lazy list): "Document History", the search (title,
  instant, any case; shown once there are documents), then the cards newest first as the server sends them. Read when
  the tab shows, each time it shows again (back from the viewer: access may have changed) and on pull. A failed first
  read is the tab's error with Retry and the request id; a failed refresh is a banner over the list. Empty: "No
  documents available" with the hint; no match: "No documents match “…”".
- **Card:** a lock for a locked one, the title (two lines, then …), the date dd.MM.yyyy ("—" when missing; Flutter
  showed today), the category chip (teal for results shared with every doctor, grey for private ones, the 025-2 form
  chip too, an unknown new code humanised), the shared-with-team mark (screen reader: "Visible to all doctors of this
  patient"), "Uploaded by …" on a locked one (a name as given; "Doctor" / "Patient" / "Another user" in the app's
  language). Open only with a file to fetch (`canView` and a `url`); at 150% text the Request access button goes under
  the details. A 025-2 form's PDF reads "Form 025-2
  (21.10.2026)" in the app's language, by category, not by guessing from the title. Open (the whole card too) opens
  the viewer with that title; a locked card offers Request access instead ("Request sent", "Request already sent" on
  a 409; the lock stays until the owner approves).
- **Not built yet:** Upload (DOCS-03, next), the header ⋮ (Create Form with FORM-03, Create Task with TASK), Edit on a
  linked form (FORM-05 links forms to their PDFs), the deep-link outline (PUSH-03), the "Requested" chip (no backend
  flag).
- **Checked against dev on the emulator:** patient 14's blood test (shared) opens in the viewer (dev's real PDF); the
  locked ECG shows its byline and Request access (not pressed on dev: a request can't be withdrawn).
- **Tests:** `PatientDocumentsViewModelTest` (4: list and search; first-read error vs refresh banner; a late failing
  read; request access sent / already sent / error), `DocumentModelsTest` (+1: openable), screenshot
  `PatientDetail_documents`.

## DOCS-03 · Upload

Built 2026-11-04. Flow `06/07-upload-document.md`; spec 06 §4.2, §9. Not a board screen (the board's Documents tab
has the Upload button); built in the existing style. Started from the Documents tab's "Upload".

- **Sources** (`ui/documents/DocumentUpload.kt`): Upload PDF (the PDF picker; the file is typed by its bytes and only a PDF
  or a JPEG/PNG goes, else "Only PDF and image files can be uploaded."), Take Photo and Choose from Gallery (one
  JPEG, uploaded as the image itself: Flutter wrapped it in a PDF), Scan (multi-page): camera, "Add another page?"
  with "2 pages scanned", Finish (or the camera cancelled with pages taken) → one PDF through DOCS-02's writer, named
  `scan_20261104_0930.pdf` on the practice clock. Camera refused for good → "Camera access is off…" with Open
  settings.
- **Title & type sheet:** the title prefilled (the file name without its extension, or "Scanned document (2 pages)",
  plural rules; an emptied title falls back to it; at most 120 characters); the type is required (chips in two
  headed groups, medical results shared with every doctor, then private types; Add stays disabled with "Select a
  document type" under the choices until one is picked);
  "Large file: the upload may take a while." above 10 MB; Cancel with scanned pages asks "Discard the scanned
  pages?" (a drag or a scrim tap too).
- **Upload:** multipart `file` (the right content type and name) with `title` and `category` as form fields and the
  clinic as a query parameter (dev's OpenAPI lists them as request parameters; Flutter sent fields). A card over the
  list shows the title, the share sent once the size is known, and Cancel ("Upload cancelled"). Success: "Document
  “…” uploaded" and the list read again (the new document on top). Failure: the banner with the request id and Retry
  sending the same bytes (kept in memory only; no offline queue, flow §6); a 404 says "Patient not found". Over
  25 MB is refused before sending ("The file is too large (max 25 MB)"); an empty file says "No file data to upload".
- **Demo:** uploads are kept in memory per patient, listed first, and open as what was uploaded. **Checked on the emulator in demo mode** (an upload on dev
  can't be deleted): a two-page camera scan, the type required, uploaded, on top of the list as an X-ray.
- **Not built:** the in-visit entry with `appointmentId` (folder 05; the repository takes it), Quick actions / ⋮
  entries (later tickets), HEIC conversion (the gallery picker already returns JPEG), several uploads at once (one at
  a time: Upload is disabled while one runs).
- **Tests:** `DocumentUploadViewModelTest` (4: PDF naming, empty and too large; the type required, then the multipart
  body with title fallback, category and clinic; the scan loop to a 2-page PDF and the discard question; failure with
  Retry, Cancel of a running upload), `DemoBackendTest` (+ upload), screenshots `Upload_details`, `Upload_status`.

## FORM-01 · Form models and dental-chart codec

Built 2026-11-04. Spec 06 §3.2–3.3. No screen.

- **Models** (`data/model/FormModels.kt`): `PatientForm` as dev's OpenAPI `PatientFormDto` lists it (every field of the
  025-2, the dental chart as a flat string map, follow-ups, the linked document, the signature fields, clinical-engine
  disease and chip selections, `createdByDoctorId`); read leniently (an old string `formNumber` reads as a number,
  unknown keys ignored). Saving sends `FormRequest`: the same without the server's fields (signature requested /
  signed at / signature image, creator), null fields left out. **One ICD system spelling:** Flutter sent "ICD10" from
  the picker and "ICD-10" from the clinical engine (06 §10); a save now always sends "ICD10" (the ticket's constant).
  Dates go as `YYYY-MM-DD`; an empty chart and empty lists are left out. Templates: only
  `025-2` (06 §3.1).
- **Dental chart** (`data/forms/DentalChartCodec.kt`, ported from Flutter's `dental_chart_codec.dart`): FDI keys
  ("11"…"48", primary "51"…"85"), legacy "UR1" keys normalised and migrated, the dentition meta key and row widths (16
  / 10), editable rows `TOP_{row}_{cell}`, history rows `TOP_HIST_{i}_{cell}` with their date and doctor, the next
  history index, the prefill of a new 025-2 from the patient's latest (teeth and history carried over, the latest's
  editable rows become history dated and signed with this visit, empty rows dropped), dd.MM.yyyy history dates; `DentalCode`, Flutter's twelve chart codes (O, R, C, P, Pt, П, A, I, II, III,
  K, И).
  **Fixed on the way:** when a chart held both "11" and "UR1", Flutter's migration kept whichever came first in the
  map; the FDI value now always wins. Flutter had no codec tests (the plan's "ported tests" don't exist); written
  here.
- **Tests:** `DentalChartCodecTest` (5: FDI keys for both dentitions and normalisation; dentition and widths;
  migration with the FDI value winning in either order; editable and history rows, sparse and ordered, out-of-range
  cells dropped, next index; prefill), `FormModelsTest` (3: lenient read, the request without server fields, one ICD
  spelling; days and empties left out; the dental codes).

## FORM-02 · Forms repository

Built 2026-11-04. Spec 06 §7 (and §3.6–3.7). No screen.

- **Repository** (`data/forms/FormsRepository.kt`): `list(patientId)` (`GET /patients/{id}/forms`, one bad row never
  drops the rest, newest first by date then id) kept per patient as a flow (`forms(patientId)`) for the Forms tab, the
  documents' Edit and the prefill; `save(form)` POSTs a new form and PUTs an existing one (FORM-01's request: no
  server fields), and the answer replaces the cached form; `requestSignature` (`PUT …/request-signature`, `{}`);
  `linkDocument` (`POST …/link-document?documentId=`); `searchIcd10(q, lang, limit = 20)` (`GET /icd10/search`;
  dev answers `{code, title, subtitle}` in en, ru and uz, checked; rows without a code dropped); `latest0252`. Nothing that
  ends after a sign-out lands in the cache, and a list read that a save, a signature request or a link overtook is
  dropped; cleared on sign-out.
- **Replacing a document's file** (`DocumentsRepository.replaceFile`, `PUT …/documents/{id}` multipart, the file only,
  its own content type): a re-saved 025-2 keeps its document (06 §3.6).
- Checked against dev's OpenAPI (every path and answer: request-signature and link-document answer the form) and the
  ICD search with real reads; dev has no form for the seed patients, so nothing was written there.
- **Demo:** forms in memory per patient (create, update replacing the content but the server's fields, signature
  requested, document linked), five dental ICD-10
  codes for the search, a replaced file served back.
- **Tests:** `FormsRepositoryTest` (6: the lenient, ordered, cached list and the latest 025-2; POST then PUT with the
  cache taking each answer and no signature field sent; signature request, link and ICD search paths and parameters;
  a read after a sign-out; the file replacement; an overtaken read and a late save), `DemoBackendTest` (+1).

## FORM-03 · 025-2 PDF

Built 2026-11-04. Spec 06 §3.6; D-05 / BE-01 (backend rendering is still the better answer; this is the app-side
renderer until then). No screen; FORM-04's save uses it. A "025-2 PDF" check (make, view, save) on the debug Spikes
screen.

- **Layout, shared** (`data/forms/Form0252Pdf.kt`, Flutter's `_build0252PortraitContent`): landscape A4, 40 pt
  margins; the clinic, the order line and "STOMATOLOGIK BEMORNING TIBBIY KARTASI" with Nr., date and patient id; the
  bordered patient block (the id as P-00612, the gender in Uzbek: Erkak / Ayol / Boshqa); every section in the form's
  order with its grey band (the ICD code and name above the doctor's diagnosis); the dental chart (each history row
  with its date and doctor, this visit's rows; the upper jaw's rows above the upper FDI numbers, the lower jaw's below
  the lower numbers, so a lower-jaw finding never prints under an upper tooth (UIT B05, 2026-12-03); primary teeth;
  older single-value charts as one row per jaw); the return visits table; the patient's
  signature with its date. The official form's **Uzbek labels in every app language** (as Flutter). Dates dd.MM.yyyy.
  Text flows onto new pages and a section band keeps a line with it; a paragraph longer than the page is split
  between words (Flutter's `MultiPage` did the same), and so is a return visit's finding; the dental chart keeps to
  one page when it fits one, and a history row never leaves its date and doctor behind.
- **Drawing, per platform** (`utils/PdfPages.kt`): simple commands (text in a box, rectangles, lines, images) with
  `measurePdfText` and `renderPdf`: Android `PdfDocument` + `StaticLayout`, iOS `UIGraphicsPDFRenderer` + attributed
  strings, both with the system fonts, so Cyrillic and Uzbek Latin need no bundled font (Flutter loaded DejaVu Sans).
- **Checked on the emulator:** a sample form (Cyrillic name, a 60-sentence treatment, a chart with history, a return
  visit) → 3 pages, 85 KB, shown in `PdfView` and pulled off the device: page 1 as above. **iOS: compiled and linked,
  not run yet** (the next simulator pass).
- **Tests:** `Form0252PdfTest` (6, with a fake text measure: the header, patient block and section order with the ICD
  line; the chart's rows and notes around the numbers, primary and legacy charts; a long note split across pages with
  nothing lost; the return visits and the signature only when present; a page-long return visit split; 25 history rows with their
  captions).

## CLIN-01 · Clinical engine API

Built 2026-11-04. Spec 02 §5.1–5.2 (the engine fills the 025-2; its panel is CLIN-02, used by FORM-04). No screen.

- **Models** (`data/model/ClinicalModels.kt`): `LocalizedName` with `forLocale` (Uzbek, also Cyrillic, and English
  fall back to Russian, as Flutter), groups, diseases (ICD codes; chips on the detail read), chips (field, labels,
  `[X]` variables, priority; occlusion chips add the Angle class and an ICD hint), shared oral-cavity / X-ray texts
  (chip id `shared.<id>`, the groups they `correlates` with: new on dev, not in Flutter's model), top diagnoses, the
  synthesize request and answer, and the engine's field names (`ClinicalField`). Every field has a default: Flutter's
  `as String` casts threw on a missing one and the whole list was lost.
- **Repository** (`data/clinical/ClinicalEngineRepository.kt`): groups (ordered; read once per sign-in), diseases of
  a group, one disease with its chips (row by row: a bad chip is dropped, not the disease), top diagnoses (5), chip search (`q`, `locale`, 15), occlusion chips (once per
  sign-in), shared texts by type, `synthesize(locale, diseaseId, selections)` → the field texts, and **`recordUsage`**
  (`POST /record-usage {diseaseId}`): on dev and never called by Flutter, which is why the doctor's top-diagnoses list
  is always empty; FORM-04 sends it when a form with a disease is saved. Failures come back typed (Flutter turned them
  into empty lists). Every path checked against dev's OpenAPI and with real reads (groups, diseases, a disease's
  chips, chip search, occlusion, shared mucosa and X-ray); synthesize and record-usage were not called on dev
  (record-usage writes, synthesize may count usage).
- **Demo:** one group, two diseases with chips (one with an `[X]` variable), an occlusion chip, two shared texts;
  synthesize joins the picked chips' texts (shared texts too) per field with the variables filled in.
- **Tests:** `ClinicalEngineRepositoryTest` (4: language fallbacks; lenient, ordered, once-read groups; a disease's
  chips and variables, occlusion by priority, shared texts as chips; the synthesize body, record-usage, search and top
  paths), `DemoBackendTest` (+1).

## CLIN-02 · Clinical engine panel

Built 2026-11-04. Spec 02 §5.3; board `DaPatients` form editor, "Clinical engine" card. A component of the 025-2
editor (FORM-04 hosts it and writes the texts into the form).

- **Panel** (`ui/forms/ClinicalPanel.kt`): before a disease, the hint, the doctor's frequent diagnoses as shortcuts
  (top 5) and "Choose a disease" (a sheet: groups, then the group's diseases with their ICD codes). With a disease:
  its name and codes with Change, the phrase search (from 2 letters, 350 ms after typing; a hit joins its field),
  then the chips per form field in the form's order (complaints, disease development, objective examination,
  occlusion with the occlusion chips, oral cavity and X-ray with their ready texts, the disease's group's texts first,
  treatment stages 1 and 2, recommendations); a picked chip with `[X]` values shows a field per value. Every title is
  translated (Flutter's were hard-coded English and Uzbek).
- **Choosing a disease** picks all its chips (as Flutter); occlusion and ready-text picks stay. **Apply** (the
  board's button) synthesises once and hands the texts, the disease and the picks to the form. **Changed from
  Flutter:** it re-synthesised 350 ms after every toggle and wrote over the form's fields, including what the doctor
  had just typed; now nothing changes in the form until Apply. A saved form's disease and picks come back as they
  were, without synthesising (picks found by search included: their own disease is read to show them; a failed restore
  is retried with Retry). Choosing another disease cancels a running Apply.
- **Not gated by plan:** the board marks the card PRO, but the backend has no feature code for the engine and Flutter
  showed it to everyone; left open (an open point for the user, in the README decisions).
- **Tests:** `ClinicalPanelViewModelTest` (6: the catalogue loads once with the frequent diagnoses, a group's
  diseases; a chosen disease picks its chips and keeps occlusion picks, values, the group's X-ray text first, Apply
  once with the exact selections; the search's two letters and pause, a hit joining its field; a saved form restored
  without synthesising; an Apply overtaken by a disease change; Retry restoring a saved form with a searched chip),
  screenshots `Clinical_empty`, `Clinical_disease`.

## FORM-04 · 025-2 editor

Built 2026-11-04. Flow `06/10-medical-form-025-2.md`; spec 06 §3.4–3.7. Board `DaPatients` "Form 025-2 editor"
(section chips, the read-only head, General with ICD-10, Clinical engine, Anamnesis, Dental chart, Examination and
treatment, Return visits, Patient signature, the Cancel / Save Form bar). Route `ShellRoute.Form(patientId, formId,
opened)`, opened from the Forms tab and a form document's Edit (FORM-05).

- **Opening** (`ui/forms/FormEditorViewModel.kt`): the patient and their forms read together. A **new** form: today on
  the practice clock, the patient's name, **gender** (Flutter never set it), address and age at the form date, and
  the latest 025-2's chart carried over (its teeth and history; its rows become dated, signed history:
  `DentalChartCodec.prefillFromLatest`, dated and signed by that form as in Flutter; each history row is tagged
  `{jaw}_HIST_{i}_dentition`, ours, so rows for the other teeth are hidden after a dentition switch, in the PDF too).
  If only the forms list fails, a new form opens empty with "The previous chart couldn't be loaded". An **existing**
  form: as saved, legacy tooth keys migrated. The chronic-disease warning once per patient per session (shared with
  the record).
- **Screen** (`ui/forms/FormEditorScreen.kt`): the section chips jump to their section; the head (patient id, date,
  name, gender, age); General (address, job, diagnosis) with the **ICD-10** chip (×) and search (250 ms, the app's
  language, 20 hits, "No matches"); the **clinical engine** card (CLIN-02; Apply writes its texts into their fields
  and the disease as the diagnosis with its first code, only fields it returned); anamnesis; the **dental chart**
  (adult / primary teeth, the codes legend, per jaw the read-only history rows with their date and doctor, the FDI
  numbers, editable rows whose cells offer the twelve codes or blank, Add row / Remove row; 40 dp cells (the visit
  chart's tooth height; 48 dp would widen the 16-tooth row further, accepted below the 48 dp target), each read out
  as "Tooth 36, Pt"; the grid scrolls sideways on a phone, both jaws together, the edge with more teeth beyond it
  fading (UIT B54, B55); ICD-10 results scroll into view above the keyboard as they arrive (UIT B56); a tooth's own stored code shows read-only under its number, as Flutter's form; switching the teeth
  clears the editable rows); examination and treatment with the doctor ("… · set on save"); **return visits** (a sheet with the
  month and the findings; edit, remove); the **signature** (received with its date and "save again to refresh the
  PDF", requested, or Request patient signature, which saves a new or changed form first).
- **Save** is one pipeline: the form (POST / PUT) → its PDF (FORM-03) → the document (category `FORM_025_2`, "Form
  025-2 (2026-11-04)", `form_025-2_2026-11-04.pdf`: the linked document's file replaced, else uploaded and linked) →
  the disease's usage (CLIN-01). A failing step says which ("The form is saved, but its PDF couldn't be …") and Save
  goes on from there (a form edited since, or saved by a signature request, is saved and its PDF remade): the form
  isn't posted again and an uploaded PDF isn't uploaded again (flow §8; Flutter could
  leave a form without its PDF or upload a second one). Then back with "Form saved successfully". **Validation:** at
  least a diagnosis or complaints (flow Fix; Flutter's validators were empty). Unsaved changes ask before leaving; no
  leaving while saving.
- **Not built:** speech input on the text fields (AI-06, later in M5), the ⋮ "Open PDF", the embedded mode for the
  visit screens (APPT-04 builds it on this ViewModel, with its parent's save contract), a sticky dirty indicator;
  editing a tooth's own code (the visit chart, DENTAL-01). ICD search failures say so, with tap to retry.
- **Tests:** `FormEditorViewModelTest` (11: a new form from the patient and the latest chart (history dated and signed
  by it), the chronic warning once; an edit after a failed step saved again with the uploaded file replaced; a
  signature request after a failed save; a new form without the previous chart;
  validation, then the whole pipeline in order; a failed link retried alone; an existing form PUT with its file
  replaced; the engine's texts and diagnosis; the ICD search's 250 ms and a pick; a signature request saving first;
  chart cells, rows, dentition and the discard question), screenshot `FormEditor_top`. Checked on the emulator with
  FORM-05 (next ticket), in demo mode.

## FORM-05 · Forms tab and template picker

Built 2026-11-04. Flow `06/09-forms-tab-and-template-picker.md`; spec 06 §2.7, §3.1. Board `DaPatients` "Forms" tab
(header "Forms" with the count and Create Form, the empty card, rows with badges) and its template menu ("Select
Form Template").

- **Tab** (`ui/forms/PatientForms.kt`, the record's fifth tab "Forms", not "Prescriptions"): the patient's forms
  newest first (date, then id), each card: icon, "Form 025-2" (an unknown template "Form {id}"), the date, the badges
  **Signed ✓** / **Signature requested** and **No PDF** (no linked document), chevron; the whole card opens it in the
  editor; from 150 % text the badges go under the date. A screen reader hears one line ("Form 025-2, 05.11.2026, Signed ✓"). Empty: "No forms yet". A failed read
  is "Could not load forms" with Retry and **no Create Form** until the list is known (flow §6: Flutter showed the
  empty state, inviting a duplicate); a failed refresh is a banner over the list. Read each time the tab shows;
  the list is the repository's cache, so a form saved in the editor is there on return.
- **Create Form** (in the header, as the board) opens the **template sheet** with the one template and its
  description "Dental outpatient card (Uzbekistan form 025-2)"; kept although there is one template, as the board
  shows it (flow §13 leaves it open). Navigation passes ids only (`ShellRoute.Form(patientId, formId)`).
- **Documents tab**: a document that is a form's PDF gets **Edit form** beside Open (flow 06/06 §3.3; it needs the
  link and access, not the file); the tab reads the forms too and, if they fail, says why Edit is missing. The localised "Form 025-2 (date)" title now takes the form's day from the uploaded title (the upload's
  date is the server's day, a day off around midnight in Tashkent). The demo backend stamps uploads with today.
- **Not built:** long-press "Open PDF" / "Request signature" (flow §7 target), year dividers, the author line for
  forms by other clinic doctors (flow §13 open), Create Form in the header ⋮ and Documents ⋮ menus (the record has
  neither menu yet), forms in the activity timeline (flow 06/11).
- **Tests:** `PatientFormsViewModelTest` (2: newest first, a saved form shown without another read, PDFs mapped to
  their forms; a failed first read as an error, a failed refresh as a banner), screenshots `PatientDetail_forms`,
  `PatientDetail_formsEmpty`, `FormTemplate`, `PatientDetail_documents` (Edit form). **Emulator (demo mode):** Forms
  tab empty → Create Form → template → editor (prefilled) → diagnosis → Save → "Form saved successfully", back on
  Forms with "1 form" and no "No PDF"; Documents shows "Form 025-2 (05.11.2026)" with Edit form (opens the saved form)
  and Open (the PDF, diagnosis in it). FORM-04's editor checked end to end with it.

## CARE-01…03 · Care partnerships

Built 2026-11-06. Spec 06 §5, flows 06/12, 06/13, 06/14, tickets CARE-01…03. Board `DaPatients` partnerFind,
partnerships, partnerDetail (`data/care/CarePartnershipsRepository.kt`, `data/model/CareModels.kt`, `ui/care/`).
- **Data (CARE-01):** `GET …/partners/search?q&profession&limit=30` (the server leaves the doctor out and filters by
  country, Uzbekistan by default), `GET /care-partnerships`, `GET …/{id}`, `POST /care-partnerships`, `POST
  …/{id}/accept|decline|cancel|complete` with `{}`, `GET|POST …/{id}/progress`. Any 2xx is success (Flutter: only
  200). Statuses PENDING, ACTIVE, DECLINED, COMPLETED, CANCELLED (the backend's enum); anything else reads as Unknown.
  The doctor's side is the server's `viewerRole`, else their profile id against the two ids, else unknown (no actions,
  no guessed label; Flutter defaulted to "You sent"). Shapes checked in the backend source; dev GETs: no partnerships,
  three doctors in search.
- **Entries:** the patient record's ⋮ (new; doctors only, the board's more sheet carries just these two here since the
  others are Quick Actions): Find therapy partner, Care partnerships (this patient's). A partnership notification opens
  the list (the inbox row carries no partnership id).
- **Find therapy partner (CARE-02):** "Find a partner doctor in Uzbekistan for {patient}", Doctor name and Specialty
    (free text) searched 300 ms after typing in the doctor's own country (`locationCountry`; none lets the server use
  Uzbekistan), any answer for older text dropped as soon as the text changes; rows with photo (brand fallback), name, "profession
  · clinic · city" (or "Shifa doctor"), "Already a partner for this patient" when a pending or active partnership with
  that doctor exists; one picked (check, again lets go; a pick that leaves the results is cleared). The action bar:
  "Invite {name}", Specialty requested (the doctor's profession, else the filter; once typed it stays when another doctor is picked), Message (500), Send invite → the
  partnership's detail replaces the search (Back returns to the patient). A pending duplicate (409) says "This invite is
  already waiting for an answer."; a typed message asks before leaving.
- **List (CARE-03):** chips All · Needs my answer · Active · Sent · Finished; from a patient only theirs with "For
  {name}" and Show all; invites waiting for my answer first (dot on the avatar), then the latest change; row: patient,
  "with {other doctor} · specialty", status chip ("Pending — needs your answer" / "Pending — waiting for {name}" /
    "Pending" when the side isn't known / Active / Declined / Cancelled / Completed / Unknown) and the day. Empty: "No care partnerships yet" + hint (+ Find
  therapy partner from a patient). Pull to refresh; read again on return.
- **Detail (CARE-03):** patient + Open patient, status chip, Invited by / Partner, specialty requested, the quoted
  message, the hint by side; actions by status and side (partner: Accept, Decline; initiator: Cancel invite; active:
  Mark completed), each after a question (Decline and Cancel red); the server's answer replaces the partnership, a
  failure reads it again. Progress updates oldest first, mine on the right, "name · 06.11.2026, 11:22" in the practice
  zone (Flutter showed the raw string); a failed read has Retry and leaves the rest working (a failed refresh says so
  above the updates read before; a read older than a post never hides it); composer only while active
  (1 000 chars), a failed send keeps the text; an unsent update asks before leaving. A 404: "This partnership no
  longer exists".
- **Codex review:** stale answers during the pause, the doctor's country, a neutral chip for an unknown side, posted
  updates kept, the specialty following the pick, refresh failures shown (answers in `codex/CARE-01-03.md`).
- **Not built:** a country picker (the doctor's own country is sent), the 138-profession picker for the specialty (free text, as
  Flutter), the doctor preview sheet, "Refer…" from an appointment (`originatingAppointmentId`), offline caching.
- **Demo:** `DemoCare` (the demo doctor 9001 on both sides: Dilnoza with Madina active and two updates, Jasur's invite
  from Behzod waiting, Malika's completed; a directory of five; the backend's rules and 409).
- **Checked:** emulator, demo: Dilnoza ⋮ → Find → "endo" → Zarina → message → Send → the detail (pending, Cancel
  invite) → Back to the patient; ⋮ → Care partnerships (Dilnoza's two, Show all) → Jasur's invite → Accept (question) →
  Active → an update posted → Mark completed (question) → Completed, no composer; the partnership notification → the
  list. Dev (reads only): Jasur Aliyev's list empty with Find, the search lists the three dev doctors. Demo mode off.
- **Tests:** `CareViewModelsTest` (search on open and as typed, skipped rows, partners marked, pick and its specialty,
  the invite body, 409, the discard question, stale answers dropped, list order / filters / Show all / unknown side,
  the detail's question, server answer, posting only when active, a failed post kept, a failed progress read, 404),
  `DemoBackendTest` (the demo rules); screenshots `Care_find`, `Care_find_empty`, `Care_list`, `Care_list_empty`,
  `Care_invite`, `Care_active`.

## TWIN-01 · Patient twin tab

- **Source:** the Sevara design canvas, board 5 "Patient twin" (not in `docs/design`; decision D-25). Backend:
  `GET /patients/{id}/twin` (backend branch `feature/patient-twin`).
- **What it shows**, top to bottom, each in a white card:
  1. **Digital twin:** the layer switch (`SegmentedTabs`: Skeleton, Muscles, Vessels, Skin), the figure, the chosen
     region in words (status, why it needs attention, how much is known and since when), the model's credit line.
  2. **Always relevant:** allergies and regular medication.
  3. **History:** days as columns on one time axis (practice time), regions as rows; the region names stay in place
     while the days scroll and it opens at the newest day; a planned visit is outlined in the warning colour.
  4. **By organ:** all sixteen regions as chips with their counts, then the chosen region's entries with the quote.
- **The figure** (`TwinFigure`): from 560 dp wide a 720 x 800 stage (scaled down to fit) with ten labels at the sides
  and a leader line to each place on the body; narrower, the figure alone with the labels in a grid under it. A
  region's status is a mark and never colour alone: a red disc with "!" (attention), a filled teal dot
  (information), a hollow ring (nothing recorded). Pictures are stacked bottom to top: faint organs, the muscle
  layer, lit organs, the skeleton, the vessel layer, lit bones and teeth, the skin layer.
- **Pictures:** sixteen 720 x 1648 WebP layers in `composeResources/files/twin`, rendered from BodyParts3D. They are
  read with `Res.readBytes` and decoded when the tab needs them (`rememberTwinPictures`, only the ones on screen),
  so they are not in the web's resource warm-up and a phone holds a few of them at a time, not all.
- **Rules kept:** the tab is second for doctors and absent for clinic staff (`recordTabs`); a failed re-read keeps
  what is shown; the first open chooses a region that needs attention, else a body region with information.
- **Not built:** see the log line of 2026-12-07 in `README.md`.
- **Tests:** `PatientTwinViewModelTest` (first region, error and re-read, kept choice, pictures needed, history by
  practice day, the tabs per role), `DemoBackendTest` (the demo twin).

## TWIN-02 · Twin briefing

Built 2026-12-07 (D-28, the user's call after the first test of the twin on development). Not in `docs/design`.

- **What:** a short written briefing of the twin, so the doctor need not read every entry: of the whole patient, of
  one region, or of one tooth. `POST /ai/twin-briefing/{patientId}` with `region`, `tooth` and `language`
  (`AppLanguage.aiCode`); the answer is the text and the number of confirmed facts it was written from.
- **Where:** "Brief me on this patient" under the figure; "Brief me on <region>" in the chosen region's summary;
  under Teeth the teeth that have facts show as chips ("All teeth", 46, 36…) and the briefing follows the chosen one.
  The buttons show only with the plan feature `PatientBriefing` and only where there are confirmed facts.
- **The dialog:** `TwinBriefingSheet` (`ShifaDialogSheet`, AI tone): "Writing…" while it runs, then the text and
  "Written from N confirmed facts"; a failure shows the message with Retry. Closing it drops the text; nothing is
  stored.
- **Rules:** only confirmed facts are sent to the model, never the transcript, never the patient's name; a region or
  tooth without confirmed facts is answered 400 by the backend and the button is not offered for it.
- **Demo:** `DemoTwin.briefing` answers from the demo twin.
- **Not built:** reading it aloud, keeping a briefing, a briefing per document, screenshot tests.
- **Tests:** `PatientTwinViewModelTest` (a briefing for the chosen tooth; one that fails says so), `DemoBackendTest`.

## TWIN-03 · Views with their own groups

Built 2026-12-07 (D-30, the user's call; shown first on board 6 of the Sevara design canvas). It replaces what TWIN-01
says about four layers, ten labels and sixteen regions.

- **Views:** `TwinLayer` = Organs, Skeleton, Muscles, Vessels, Skin. Organs is the former Skeleton layer (organs over
  a faint skeleton); Skeleton is bones only. Each tab shows the number of confirmed facts and documents its groups
  hold. How a view's pictures stack is in the enum (`file`, `body`, `bodyUnder`, `faint`, `skeleton`, `lightsUnder`).
- **Groups:** `BodyRegion` lists the backend's 45 places, each with its view. With a picture and a label on the
  figure: 7 organs, 9 bone groups (skull, teeth and jaw, spine, ribs and breastbone, shoulder and arm, wrist and
  hand, pelvis and hip, thigh knee and shin, ankle and foot), 10 muscle groups, 7 vessel groups, 4 skin areas.
  Listed under the figure only: ears nose throat, hormones, reproductive organs, the vessels of arms legs and head,
  and "in general" for bones and joints, muscles and skin. General belongs to every view.
- **Teeth:** `TEETH_MOUTH` is the skeleton view's "Teeth and jaw". Tooth numbers, the tooth chips and the tooth
  briefing (TWIN-02) are unchanged; a twin whose teeth need attention opens in the skeleton view on them.
- **Choosing:** the list under the figure offers General and the groups of the view shown. Another view keeps the
  chosen place when it belongs there, else opens on its own group that needs attention or holds information, else
  on none. Choosing a place of another view (from code) brings its view.
- **Attention in red:** one teal picture per group; `attentionFilter` (a colour matrix) shows it in red when the
  group needs attention. The four older pictures (`twin_bones_teal`, `twin_spine_teal`, `twin_teeth_teal`,
  `twin_teeth_red`) are removed.
- **Side:** `TwinEntry.side` (LEFT, RIGHT, BOTH) shows after an entry's title ("Meniscus tear · right").
- **Pictures:** 42 WebP layers now (12 kept, 30 `twin_g_*`), still read only when shown. The label positions
  (`FigureSpot`) were computed from the pictures; a test keeps the labels of one side from overlapping.
- **Briefing:** the patient briefing stays on top of the tab in every view; "Brief me on <group>" works for every
  group (the backend takes any place name).
- **Not built:** a back view (the back muscles are mostly behind the body), a briefing per view, vessels of the
  limbs and head as pictures (the anatomy model has none), screenshot tests.
- **Tests:** `PatientTwinViewModelTest` (the view of the first place, counts per view, groups per view, what a view
  opens on, every place in one view, label spacing, the pictures a view needs), `DemoBackendTest` (45 places, a side).

## TWIN-04 · One fact, several doctors; the teeth in the organs' view

Built 2026-12-09 (D-32), from two findings of the user's test on development.

- **One fact, several doctors.** The backend merges an allergy or a regular medicine that several visits confirmed
  into the oldest entry and lists every confirmation in `confirmedBy` (doctor, date, visit), oldest first
  (`PatientTwinRules.mergeRepeated`: same type and the same wording without letter case, punctuation and extra
  spaces). So that two visits use the same wording, the fact extraction of a new visit is told what the record
  already holds. In the app `TwinEntry.confirmers` names each doctor once ("Confirmed by A, B" in always relevant,
  the history and the group's list), and `visitOf(me)` opens the viewer's own visit of them. Facts confirmed before
  this change in two wordings stay two entries. Other fact types are not merged.
- **The teeth in the organs' view.** `BodyRegion.TeethMouth` stays a group of the skeleton view and is a guest of the
  organs' view (`alsoIn`), listed after ears, nose and throat, lit with the same picture and labelled on the left
  (`alsoSpot`; the right side has the eyes' label at that height). `viewFrom` keeps the view shown when it offers the
  chosen place, so a twin whose teeth come first opens in the organs' view on them. The tooth chips and the tooth
  briefing are unchanged. Both views count the teeth's facts in their tab.
- **Demo:** the allergy is confirmed by the demo doctor and the orthopaedist.
- **Tests:** `PatientTwinViewModelTest` (the view the twin opens in, the teeth in both views and their label side,
  names once each, the viewer's own visit). No screenshots.

## TWIN-05 · The history read with the body

Built 2026-12-10 (D-34, the user's call: the history of the Twin tab was "overwhelming"; proposal 5 of the twin
redesign, a Claude design canvas, not in `docs/design`). Compiled for Android
and its tests pass; not yet run on a device or on the web.

- **Layout** (`PatientTwinContent`): one card. Heading, the always-relevant facts as `AlertChip`s, "Brief me on this
  patient", the view tabs, then the figure with the region summary and, from `ShifaDimens.TwinSplitMinWidth` (1080)
  wide, the history beside it (at most 880 tall, its entries scroll inside); narrower, the history follows under the
  figure and runs with the page.
- **The history** (`TwinHistoryPanel`): the coverage (since when, the next visit; entries, doctors, documents), the
  timeline (period tabs when more than one year holds anything; the axis is the years, or the months of the chosen
  or only year; one row per place with something on file; a mark per month, bigger and numbered from two entries),
  its legend and the places of the view shown that hold nothing yet, the filter chips (`HistoryFilter`), under Teeth
  the tooth chips, the search, the scope switch (Whole patient / the chosen place), and the entries on a dated rail
  under their year (`HistoryRow`: the design system's timeline row with a `StatusBadge`: Confirmed, To confirm,
  Planned, Document).
- **State:** `whole` (true until the doctor chooses a place; the first read's own choice of a place does not narrow
  the history), `year`, `filter`, `search` in `PatientTwinUiState`. The logic is plain functions in
  `TwinHistoryModel.kt`.
- **Components reused:** `SegmentedTabs`, `ShifaChip` in a `ShifaCarousel`, `ShifaSearchField`, `StatusBadge`,
  `AlertChip`, `ShifaLink`; tokens only.
- **What the data does not give yet:** the doctor's speciality on an entry and a readable document category (BE-45),
  and what is new since the viewer's last visit (BE-46). The entries show the doctor's name only, and a document
  says "Document".
- **Not built:** see D-34. No screenshot tests or previews.
- **Tests:** `PatientTwinViewModelTest`: the entries by practice day, the coverage, the timeline's rows, marks and
  positions, the filters and the search, the history's scope and clearing it.

## TWIN-06 · The live 3D body

- **What the doctor gets:** the body in the Twin tab is a 3D model. Drag turns it, a pinch (or the wheel, once the
  body was touched) zooms, a tap on a group chooses it exactly as its label does, and the view flies to the chosen
  group. "Reset view" under the stage puts the body back. Groups with something on file are teal, groups that need
  attention red, the rest pale; the skin and the bones stand around the view as a faint body.
- **Model:** BodyParts3D release 4.0 (2,234 parts), plus the five lung lobes and both rectus abdominis from release
  3.0, which 4.0 lacks (same body, same coordinates). `scripts/twin3d/classify.py` sorts the parts into the twin's
  places (by the anatomy's own names; vessels and muscle parts without a region by where they lie),
  `scripts/twin3d/build.py` thins and joins them into one mesh per place, and glTF-Transform packs each view
  (meshopt). Files: `composeResources/files/twin3d/{organs,skeleton,muscles,vessels,skin}.glb`, 4.8 MB together.
  Places the pictures never had are in the model too: ears, nose and throat, hormone glands, reproductive organs
  and the limb vessels. The skin is one mesh in the source and is cut into its four areas by the nearest bone.
- **Licence:** BodyParts3D is under CC Attribution 4.0 International since the archive's update of February 2025
  (before: share-alike). The credit line asked for is "BodyParts3D, © The Database Center for Life Science licensed
  under CC Attribution 4.0 International"; the app's `twinCredit` string still has the older wording (open: the
  user's call).
- **Viewer:** `scripts/twin3d/viewer.js` (three.js r170, OrbitControls, GLTFLoader, meshopt decoder), bundled with
  esbuild into `composeResources/files/twin3d/twin3d.js`. The app hands it the state as JSON (`twinScene`): view,
  status per place, chosen place, colours and stage light from the design tokens, and a reset counter.
- **Web:** the viewer's script is loaded the first time a twin opens and draws in a box between the label columns;
  the page box lies over the app's canvas, so labels and pictures are never drawn on top of it. At phone width the
  web keeps the pictures (`twinLiveWhenNarrow`): a headless test browser showed a blank patch over the tabs there.
- **Android, iOS:** a web view shows one page built in the app (`twinPage`); the model files go in as text and the
  viewer's messages come back as text (`TwinBodyBridge`). No network, no file access, no address.
- **Fallback:** the rendered pictures show until the 3D view is drawn and wherever 3D can't be drawn.
- **Rebuild the model or the viewer:** see `scripts/twin3d/README.md`.
- **Tests:** `TwinBody3dTest`: the scene's JSON, the files a scene needs, every view's file and its places, the
  bridge (waits for the page, each file once, a failed file again, only known places from a tap), the page.
- **Not checked yet:** a real phone (Android, iOS), a real browser with a graphics card, memory on old phones.

## TWIN-07 · Fixes from the first test on ideation (2026-12-11, the user's findings on doctor-ideation.shifa.uz)

- **The live body over the pinned tabs (web):** the body's box lies above the app's canvas; Compose cuts it at the
  list's edge but not under the record's pinned tab row. `LocalPinnedHeaderBottom` (provided by `PatientDetail` from
  the tab row's place) lets the box cut its own top (`clip-path`). Compose's wrapper around the box isn't cut with
  it, so the wrapper takes no pointer (`pointer-events: none`) and only the box does: the tabs and a card's button
  over the body get their clicks.
- **The live body over cards, trays and menus (web):** `AppOverlays` (`ui/widgets/AppOverlays.kt`) counts the open
  trays, pop-ups and menus (`OverlayOpen()` in `ShifaSheetHost`, `ShifaDropdown`, `ShifaDatePickerDialog`, the shell's
  More tray and the lock screen). While one is open the box hides and the still pictures show (front view).
  A new pop-up that can open over the twin places `OverlayOpen()` too.
- **The chosen group (the user's call 2026-12-11: dark teal, the others faded):** the viewer takes a `chosen` colour
  (`ShifaColors.Text.BrandStrong`, #007A72); the other groups fade to 0.22. A group marked for attention stays red.
- **A solid head after changing the view:** a view that had been on show kept its solid material when it went back
  to the faint body (three.js needs `needsUpdate` when `transparent` changes). Fixed in `viewer.js` (`paint`).
- **Checked:** web compiles (`compileKotlinWasmJs`), ktlint, the viewer in headless Chromium (view changes, a chosen
  group). **Not run:** the unit tests and the Android and iOS builds (no Android SDK or Mac in this session).
- **Seen in the review, not changed (the user decides):** the same allergy under two spellings shows twice in
  "Always relevant" (the profile's text and a visit fact); with the pointer over the live body the wheel doesn't
  scroll the page; the skin view's figure is anatomically complete.

## TWIN-09 · A female body for the twin (2026-12-11, the user's call: "we need to also implement woman body")

Ideation only. Until now every patient had the one male body (BodyParts3D is a man), with male organs under
"Reproductive organs" and no place for the breast.

- **Source (D-38):** the female parts are the Human Reference Atlas 3D reference organs of the Visible Human Female
  (HuBMAP / NIH; Kristen Browne, Heidi Schlehlein; whole-body file "united female" v1.8, CC BY 4.0, taken from
  `cdn.humanatlas.io`): the skin, uterus, cervix, vagina, ovaries, uterine tubes with their small ligaments, the
  breasts, the urinary bladder and the uterine vessels. HRA has no full skeleton and no muscles, and only some organs
  and vessels, so everything else is still BodyParts3D, **posed into the female body**: the trunk follows the female
  spine (width x1.24, height mapped vertebra by vertebra, depth x0.83), each leg and arm turns about its joint onto
  the female bones or the female arm's centre line, and muscles and vessels blend between those moves. 93% of the
  bone points lie under the female skin; the hands fit worst (two thirds of the forearm and hand points).
- **Left out of the female body:** prostate, testes, epididymis, seminal vesicles, deferent ducts, penis and its
  vessels, the male urethra, testicular vessels; HRA's placenta parts and the sheet-like ligaments (broad ligament,
  uterovesical pouch).
- **Files:** `files/twin3d/female/<view>.glb` (five views, 5.0 MB; same mesh names, plus `BREAST` in the organs).
  Pipeline in `scripts/twin3d` (`female_parts.py`, `pose_female.py`, `build_female.py`; README there). The viewer now
  fits the body's width too (the female body holds its arms apart) and was rebuilt (`twin3d.js`).
- **App:** the twin's answer carries `figure` (`FEMALE`, `MALE` or nothing; `PatientTwin.female`). `TwinScene.female`
  chooses the folder (`path(name)`; the phone bridge reads by path), `TwinFigure` keys the viewer by it. New place
  **Breast** (`BodyRegion.Breast`, organs view): a part of the female body, a place in the list for men. The credit
  line names both sources. Demo data: every second demo patient is female.
- **Backend (`backend-ideation`):** `BodyRegion.BREAST`, a line in the fact extraction prompt, `PatientTwinDto.figure`
  from the patient's gender (`PatientTwinRules.figureOf`: "female"/"f", "male"/"m" in any case; anything else none).
- **Not built:** a switch for the doctor when the record says "Other" or nothing (those patients keep the first
  body); female still pictures (`files/twin`: the male pictures show until the live body is drawn, and on the web at
  phone width, where the live body is off); a single organ inside "Reproductive organs" (left ovary, cervix);
  pregnancy; label positions for Breast and Reproductive organs on the still figure.
- **Not in the design:** the female body itself (the boards show one figure).
- **Known limits:** the body is the Visible Human Female, an older, heavy woman, so the posed male skeleton and
  muscles are widened to fit her and are not a female skeleton (the pelvis is BodyParts3D's); the skin is
  anatomically complete; iOS and Android not run on a device.
- **Tests:** `TwinBody3dTest` (8: + the female folder and scene; both bodies' files checked group by group, `BREAST`
  only in the female organs). Looked at in the real viewer in a headless browser: five views, Reproductive organs and
  Breast chosen.

## TWIN-10 · Sevara tells the briefing (2026-12-12, the user's call of 2026-12-11; ideation only)

The user's words: the briefing is "just a text, long text"; he wants "a robotic person figure that shows up and
explains. So speech, and as she explains, the timeline is also animated like a time row, like when you're telling a
story". Not in `docs/design` (no board has a told briefing or a picture of Sevara).

**What "Brief me on this patient / on: a place / on: a tooth" opens now** (`TwinStory.kt`, in `ShifaSheetHost`, a
dialog up to 760 wide, a tray on phones):

- **Sevara's figure** (`ui/sevara/SevaraFigure.kt`): a photo-like woman doctor (the user's call 2026-12-12: "like a
  person", "a woman doctor avatar", not the robot of the first build; the pictures are his, made with an AI picture
  tool: a fictional person). `img_sevara.webp` is her portrait (420 px, shown in a circle); `img_sevara_talk.webp` and
  `img_sevara_blink.webp` are see-through patches of the same face (mouth open, eyes closed), aligned to the portrait
  and feathered, so fading them moves her lips and lids. She rises in and blinks; a ring pulses slowly while the
  briefing is written or a step's voice is fetched and quickly while she speaks. Still with reduced motion. Her lips
  follow a fixed rhythm, not the sound. Not in the design.
- **The step she says now**, in large words, with what she is doing and "Step 2 of 4".
- **The time row** (`storyStops`): one stop per day the story tells, oldest first, ending at Today. A fact's card rises
  into place at the step that tells it (kind, title, place and tooth; an allergy in the error tone), the cards of the
  step being told carry the brand border, the day's mark pulses, and the line turns teal as far as the story has come.
  Many days scroll, and the row follows the step.
- **Controls**: the voice on or off, back, play or pause (play again at the end), on; a bar with a piece per step.
- **"Show the whole text"**: every step as a row (a tap goes to it) and "Written by Sevara from confirmed facts: N".

**How it is told** (`PatientTwinViewModel`): the briefing arrives as steps (`TwinBriefing.steps`: a text and the keys
of the twin entries it is about). Each step is spoken with the existing `POST ai/speak` and `SpeechPlayer`; the next
step's clip is fetched while the current one plays. When the voice can't be had (no plan for it, a failure, a browser
that refuses to play) the story says so once and goes on as text, each step staying as long as it reads (55 ms a
character, 2.5 to 12 s). Leaving the tab or the app pauses it. The choice of no voice holds for the next briefing of
the same patient page.

**Backend** (backend-ideation, same day): `POST ai/twin-briefing/{id}` answers `steps: [{text, entries}]` next to
`briefing` (now the steps joined). The model is asked for a story of three to six short steps that are easy to say,
allergies and regular medicine first, then in the order it happened, each step listing its facts by number; the
server turns the numbers into entry keys, so the app never trusts a key the model wrote. An older backend (no `steps`)
is told as one step, without a time row.

**Not built / open:**

- Sevara's figure is a first drawing, not a designed character; the design system has none (flagged to the user).
- The figure on the twin's body is not lit while she speaks (the dialog covers the body; the web hides the live body
  under pop-ups).
- The mouth does not follow the real sound level (the player gives none); words are not highlighted one by one.
- No screenshot tests (the goldens are recorded on macOS) and no previews yet.
- Checked in the cloud on the demo backend in a headless browser (desktop and phone width, with and without the
  voice). Not checked: the real voice and the real model's steps on ideation, real phones, iOS (needs a Mac).
- Each spoken step is one `ai/speak` call, which needs the "Ask Shifa AI" plan feature; the briefing itself needs the
  patient-briefing feature.

## TWIN-11 · The briefing after the first test (2026-12-12, the user's corrections; not in docs/design)

The user's words after trying TWIN-10 on ideation: "for the first version, it looks okay", with five corrections.
Built here:

- **The time axis is on top** ("I like the time axis be on top, not down"): dates, then the line, then the facts
  under it; a fact comes down from the axis when it is told. Read as the axis within the row; Sevara stays above it.
- **Sources for the claims** ("with a click, would land to the source ... in a pop-up or something"): the facts the
  step tells are named under its words ("Sources", `SourceChips`), and every told fact on the row can be tapped. A tap
  pauses the story and opens "Where this comes from" under the row (`SourceCard`): the fact, its kind, place and date,
  who confirmed it, what was said (the quote), and "Notes and transcript" for the doctor's own visit (another doctor's
  visit shows the fact and quote only, as in the history). An inline card, not a second pop-up over the dialog.
- **Long histories** (backend, `TwinBriefingPrompt`): every fact is marked recent (31 days), this half-year (183) or
  older, counted from today in the practice zone. The model tells recent facts in detail, the half-year briefly, and
  of older years only what a doctor must know today (chronic or lasting illness, operations, serious injuries or
  illnesses, what bears on a recent problem), years together in one step. Over 200 facts, old symptoms and courses of
  medicine go first; allergies, regular medication and the last half-year go last.

Left for now (the user's call, 2026-12-12): lips that follow the speech (today a fixed rhythm).

## TWIN-12 · Asking Sevara during the briefing (2026-12-12, the user's call "do this now"; not in docs/design)

- Under the controls: a field "Ask Sevara about this patient" (Enter sends, the user's call 2026-12-13; `AskRow`: `SpeechOrPlainField` with dictation where the
  platform has it, and a send button). `PatientTwinViewModel.ask()` stops the story where it is, sends the question
  with the last 4 turns to `POST ai/twin-briefing/{id}/ask`, and shows the answer in the words' place ("Sevara
  answers", "You asked: ...", the answer's sources as chips) and says it aloud when the voice is on. "Go on with the
  briefing" or play takes the answer away and goes on from the same step. A failed question stays in the field under
  an inline banner.
- Backend: the answer comes only from the patient's confirmed facts (the whole patient, whatever part was briefed), in
  one to three spoken sentences, with the facts it rests on; a question is never taken as an instruction.
- Demo backend: a few keyword answers (`DemoTwin.answer`). Tests: `PatientTwinViewModelTest` (answer with sources and
  voice, earlier turns sent, failure), `DemoBackendTest`.
- Test patient for long histories: the ideation backend's seed data holds "Dilfuza Rahimova" (27 visits over 10 years
  with the twin demo specialists, 59 confirmed facts in Uzbek: lasting illnesses, an accident with an operation, a
  heart attack, many small things, a recent change of medicine).

Not checked: real answers, the real voice and the long-history rules with the real model (only on ideation); phones;
iOS. Uzbek and Russian `twinAsk*` strings are a first wording.

## TWIN-13 · Faster record and twin, and the timeline's pop-up (2026-12-13, the user's calls; not in docs/design)

- The record and the twin show what was read last in this session at once and read it again behind it
  (`data/RecentReads`: in memory only, the newest 12 patients, emptied at sign-out; used by
  `PatientsRepository.appointments`, `AiRepository.timeline`, `TwinRepository.twin`). The patient and the appointments
  are read side by side.
- The twin is read with the record (`TwinWarmup`, not for clinic staff); on the web, where the live body will draw,
  the viewer and the first view's files are fetched then too (`warmTwinBody`).
- Web: the twin's 3D files carry the hash of their own folder (`data-twin3d`, written by the deploy; `main.kt`), so a
  deploy that didn't change them leaves them in the browsers.
- A mark of the timeline also opens its entries in a pop-up (`ShifaSheetHost` + `ShifaTray`, the place and the month
  as its title): the list beside the figure is small. The mark still narrows the history as before.
- The timeline's period tabs offer the years of the whole patient whatever place is chosen (a place with one year on
  file used to take them away and leave the months without their year; the user's report, 2026-12-13); with one
  year on file in all, the year stands beside "Timeline".
- Tests: `RecentReadsTest`, `PatientDetailViewModelTest`, `PatientTwinViewModelTest`, `VisitFactsViewModelTest`.

Not checked: the timings on the deployed site (measured after the deploy), phones, iOS.

## Briefing trial (TRIAL-01, 2026-12-13, ideation only)

On the ideation site "Brief me" on the whole patient first asks the briefing trial (D-40). For one of its made-up
patients a dialog shows both models' briefings as A and B (side by side on wide screens), ten score chips and an
optional note for each, the confirmed facts they were written from (folded until asked for) and "Save the scores".
Any other patient (404) is briefed by Sevara as before; so are a region and a tooth. Not in the design boards: built
from the kit (`ShifaTray`, `ShifaSection`, `ShifaChip`, `ShifaInputField`, `ShifaBanner`).

- The first "Brief me" on a patient writes the briefings on the backend and can take minutes; a model that can't be
  reached leaves one briefing and a warning, and the missing one is written at the next opening.
- The app never learns which model wrote a briefing. Results are the backend's admin route.
- Tests: `BriefingTrialViewModelTest` (5), `DemoBackendTest`, `BriefingTrialScreenshotTest` (3 pictures).
## TWIN-14 · Asking Sevara from anywhere in the record (2026-12-14, the user's call; not in docs/design)

- Sevara's face is a round button in the record's header (`SevaraButton`, under the favourite and the AI summary),
  and "Ask Sevara" stands beside "Brief me on this patient" on the Twin tab. Both open her dialog without a briefing
  (`PatientTwinViewModel.openAsk`, `TwinBriefingUi.askOnly`): her figure, the question field (Enter sends, dictation
  where the platform has it), the voice's switch, the answer with its sources, and the earlier questions of this
  dialog under it. Same plan as the briefing; not for clinic staff.
- Her dialog is hosted once per record (`SevaraDialog` in `PatientDetail`), no longer by the Twin tab, so it opens
  over every tab; it shares the twin's ViewModel (`viewModel(key = "patient-twin-<id>")`).
- No backend change: the answers come from `POST ai/twin-briefing/{id}/ask` (TWIN-12).
- Tests: `PatientTwinViewModelTest` (asked without a briefing: nothing told, the twin read for the sources).

Not checked: the header's button in the running app (the test page shows the twin only), phones, iOS. Uzbek and
Russian `twinAskTitle`, `twinAskIntro`, `twinAskHint`, `twinAskEarlier` are a first wording.

