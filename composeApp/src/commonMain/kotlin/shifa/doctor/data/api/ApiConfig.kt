package shifa.doctor.data.api

import io.ktor.http.encodeURLPathPart

/** 15 §1 and 17 §1. Paths are written without `/api/`; [BASE_URL] ends with it. */
object ApiConfig {
    const val BASE_URL = "https://api.shifa.uz/api/"
    const val DEV_BASE_URL = "https://api-dev.shifa.uz/api/"

    /** The ideation playground (doctor-ideation.shifa.uz): ideas are tried there before development. */
    const val IDEATION_BASE_URL = "https://api-ideation.shifa.uz/api/"
    const val TIMEOUT_MS = 30_000L

    /** Uploads and file downloads: 25 MB on a slow uplink needs minutes, not [TIMEOUT_MS]. */
    const val FILE_TIMEOUT_MS = 180_000L

    /** 01 §3 pre-flight: a token whose `exp` is less than this far ahead is treated as expired. */
    const val EXPIRY_GRACE_SECONDS = 30L

    object Endpoints {
        const val LOGIN = "auth/login"
        const val SEND_LOGIN_OTP = "auth/send-login-otp"
        const val SEND_EMAIL_OTP = "auth/send-email-otp"
        const val VERIFY_EMAIL_OTP = "auth/verify-email-otp"
        const val SEND_LOGIN_SMS_OTP = "auth/send-login-sms-otp"
        const val VERIFY_LOGIN_SMS_OTP = "auth/verify-login-sms-otp"
        const val SEND_FORGOT_PASSWORD_OTP = "auth/send-forgot-password-otp"
        const val FORGOT_PASSWORD_RESET = "auth/forgot-password-reset"
        const val VERIFY_KEY = "auth/verify-key"
        const val CHECK_EXISTING_DOCTOR = "auth/check-existing-doctor"
        const val CHECK_EXISTING_PATIENT = "auth/check-existing-patient"
        const val REGISTER = "auth/register"
        const val REGISTER_CLINIC_STAFF = "auth/register-clinic-staff"
        const val DOCTOR_PROFILE = "doctors/me/profile"
        const val DOCTOR_CONTACT = "doctors/me/contact"
        const val DOCTOR_BILLING = "doctors/me/billing"
        const val DOCTOR_SETTINGS = "doctors/me/settings"
        const val DOCTOR_SERVICES = "doctors/me/services"
        const val SERVICE_GROUPS = "doctors/me/service-groups"
        const val CALENDAR = "calendar"
        const val SCHEDULE_BOOK = "schedule/book"
        const val SCHEDULE_RULES = "schedule/rules"
        const val SCHEDULE_VALIDITY_PERIODS = "schedule/validity-periods"
        const val SCHEDULE_VALID_RANGE = "schedule/valid-range"
        const val SCHEDULE_DATE_SPECIFIC = "schedule/date-specific"

        fun scheduleDateSpecific(id: Long) = "schedule/date-specific/$id"

        const val SCHEDULE_BLOCKS = "schedule/blocks"
        const val SCHEDULE_BLOCKS_OVERLAP = "schedule/blocks/overlapping-count"

        fun scheduleBlock(id: Long) = "schedule/blocks/$id"

        const val PATIENTS_FOR_ASSIGNMENT = "patients/for-assignment"
        const val PATIENTS = "patients"
        const val PROPHYLAXIS_SETTINGS = "prophylaxis/settings"

        fun patient(id: Long) = "patients/$id"

        fun patientAppointments(id: Long) = "patients/$id/appointments"

        fun patientCreateAccount(id: Long) = "patients/$id/create-account"

        fun patientTestSms(id: Long) = "patients/$id/send-test-sms"

        fun patientDocuments(id: Long) = "patients/$id/documents"

        fun patientDocument(
            id: Long,
            documentId: Long,
        ) = "patients/$id/documents/$documentId"

        fun patientForms(id: Long) = "patients/$id/forms"

        fun patientForm(
            id: Long,
            formId: Long,
        ) = "patients/$id/forms/$formId"

        const val ICD10_SEARCH = "icd10/search"
        const val GEOCODE_REVERSE = "geocode/reverse"
        const val CLINICAL_ENGINE = "clinical-engine"

        fun patientDocumentDownload(
            id: Long,
            documentId: Long,
        ) = "patients/$id/documents/$documentId/download"

        fun patientDocumentRequestAccess(
            id: Long,
            documentId: Long,
        ) = "patients/$id/documents/$documentId/request-access"

        fun appointment(id: Long) = "appointments/$id"

        /** BE-10: cancel with a reason, and mark a missed visit. */
        fun appointmentCancel(id: Long) = "appointments/$id/cancel"

        fun appointmentNoShow(id: Long) = "appointments/$id/no-show"

        /** UIT B64: an in-person visit opened in its start window becomes IN_PROGRESS. */
        fun appointmentStart(id: Long) = "appointments/$id/start"

        fun appointmentChange(id: Long) = "appointments/$id/change"

        fun appointmentPaymentReminder(id: Long) = "appointments/$id/notify-payment-reminder"

        fun appointmentSignature(id: Long) = "appointments/$id/request-signature"

        const val AI_TRANSCRIBE = "ai/transcribe"
        const val SCRIBE_UPLOAD = "consultations/upload-recording"

        // SEVARA-01: a recording without an appointment, and the visits whose facts wait for the doctor's check.
        const val WALK_IN_VISIT = "consultations/walk-in"
        const val VISITS_TO_CHECK = "consultations/to-check"

        // SEVARA-03: a recording kept without a patient ("Decide later"), read again and filed when he names one.
        const val WAITING_RECORDINGS = "consultations/recordings"

        fun waitingRecording(id: Long) = "consultations/recordings/$id"

        fun waitingRecordingAssign(id: Long) = "consultations/recordings/$id/assign"

        fun waitingRecordingRetry(id: Long) = "consultations/recordings/$id/retry"

        const val AI_TRANSCRIPTION_FEEDBACK = "ai/transcription-feedback"

        fun appointmentBriefing(id: Long) = "appointments/$id/briefing"

        fun appointmentBriefingRetry(id: Long) = "appointments/$id/briefing/retry"

        fun consultationNotes(id: Long) = "appointments/$id/consultation-notes"

        fun dentalDocumentation(id: Long) = "appointments/$id/dental-documentation"

        const val VIDEO_TOKEN = "video/token"

        /** Whether the visit's patient is in its video room now (backend 2026-11-07). */
        fun videoPresence(appointmentId: Long) = "video/appointments/$appointmentId/presence"

        const val TREATMENT_PLANS = "treatment-plans"
        const val PLAN_SERVICES = "treatment-plans/plan-services"
        const val CATALOG_ITEMS = "treatment-plans/catalog-items"

        fun catalogItem(id: Long) = "treatment-plans/catalog-items/$id"

        fun clinicPayments(clinicId: Long) = "clinics/$clinicId/finance/payments"

        fun clinicFinance(
            clinicId: Long,
            path: String,
        ) = "clinics/$clinicId/finance/$path"

        fun clinicOverviewStats(clinicId: Long) = "clinics/$clinicId/overview-stats"

        fun clinicMembers(clinicId: Long) = "clinics/$clinicId/members"

        fun clinicPatients(clinicId: Long) = "clinics/$clinicId/patients"

        fun clinicPatientAppointments(
            clinicId: Long,
            patientId: Long,
        ) = "clinics/$clinicId/patients/$patientId/appointments"

        fun clinicMemberShare(
            clinicId: Long,
            doctorProfileId: Long,
        ) = "clinics/$clinicId/members/$doctorProfileId/revenue-share"

        fun clinicFinanceSettings(clinicId: Long) = "clinics/$clinicId/finance-settings"

        fun clinicInvitations(clinicId: Long) = "clinics/$clinicId/invitations"

        fun clinicInvitation(
            clinicId: Long,
            invitationId: Long,
        ) = "clinics/$clinicId/invitations/$invitationId"

        fun treatmentPlanDetail(id: Long) = "treatment-plans/$id/detail"

        fun treatmentPlanPdf(id: Long) = "treatment-plans/$id/pdf"

        fun treatmentPlanVisits(id: Long) = "treatment-plans/$id/visits"

        fun treatmentPlanLines(id: Long) = "treatment-plans/$id/lines"

        fun treatmentPlanStatus(id: Long) = "treatment-plans/$id/status"

        fun fulfillmentCandidates(id: Long) = "treatment-plans/$id/fulfillment-candidates"

        fun fulfillPlan(
            planId: Long,
            appointmentId: Long,
        ) = "treatment-plans/$planId/appointments/$appointmentId/fulfill"

        fun draftNotes(id: Long) = "appointments/$id/draft-notes"

        fun appointmentComplete(id: Long) = "appointments/$id/complete"

        fun scribeStatus(id: Long) = "appointments/$id/scribe-status"

        fun draftConfirm(id: String) = "ai/draft/$id/confirm"

        fun draftDiscard(id: String) = "ai/draft/$id/discard"

        const val AI_STREAM = "ai/stream"
        const val AI_MORNING_STREAM = "ai/morning/stream"
        const val AI_SPEAK = "ai/speak"
        const val VISIT_FACTS_COMMIT = "ai/visit-facts/commit"

        fun patientBriefing(patientId: Long) = "ai/patient-briefing/$patientId"

        fun visitFacts(appointmentId: Long) = "ai/visit-facts/appointment/$appointmentId"

        fun visitFactsTimeline(patientId: Long) = "ai/visit-facts/patient/$patientId/timeline"

        // TWIN-01: the patient twin (doctors only).
        fun patientTwin(patientId: Long) = "patients/$patientId/twin"

        // TWIN-02: a briefing written from the twin's confirmed facts.
        fun twinBriefing(patientId: Long) = "ai/twin-briefing/$patientId"

        fun twinBriefingAsk(patientId: Long) = "ai/twin-briefing/$patientId/ask"

        // TRIAL-01 (ideation): two models' briefings of a made-up patient, scored blind.
        fun briefingTrialOpen(patientId: Long) = "ai/briefing-trial/patients/$patientId/open"

        fun briefingTrialScore(briefingId: Long) = "ai/briefing-trial/briefings/$briefingId/score"

        // INTEL-11: the doctor's Intelligence chats as the backend keeps them, a rating per answer, and the
        // training consent.
        const val AI_CHATS = "ai/chats"

        fun aiChat(conversationId: String) = "ai/chats/$conversationId"

        fun aiChatTitle(conversationId: String) = "ai/chats/$conversationId/title"

        fun aiChatRating(messageId: Long) = "ai/chat-messages/$messageId/rating"

        const val AI_TRAINING_CONSENT = "ai/training-consent"

        const val SUBSCRIPTION_PLANS = "doctor/subscription/plans"
        const val SUBSCRIPTION_ME = "doctor/subscription/me"
        const val SUBSCRIPTION_CHECKOUT = "doctor/subscription/checkout"
        const val STRIPE_CONNECT_ONBOARD = "doctor/payments/stripe/connect/onboard"

        fun doctorService(id: Long) = "doctors/me/services/$id"

        fun serviceGroup(id: Long) = "doctors/me/service-groups/$id"

        const val DOCTOR_PHOTO = "doctors/me/photo"
        const val DATA_EXPORT = "doctors/me/export"
        const val DELETE_ACCOUNT_REQUEST = "doctors/me/delete-account/request"
        const val DELETE_ACCOUNT_CONFIRM = "doctors/me/delete-account/confirm"
        const val DOCTOR_CERTIFICATE = "doctors/me/certificate"
        const val DOCTOR_LOCATIONS = "doctors/me/locations"

        fun doctorLocation(id: Long) = "doctors/me/locations/$id"

        const val ME_PROFILE = "me/profile"
        const val ME_CLINICS = "me/clinics"
        const val CHAT_UNREAD = "messages/unread-count"
        const val NOTIFICATIONS_UNREAD = "notifications/unread/count"
        const val TASKS = "tasks"

        // CHAT-01 (15 §2.8).
        const val CONVERSATIONS = "messages/conversations"
        const val CONVERSATION_START = "messages/conversations/start"
        const val MESSAGE_SEND = "messages/send"
        const val CHAT_SEARCH = "messages/search"
        const val CHAT_UPLOAD = "messages/upload-attachment"

        fun conversation(id: Long) = "messages/conversations/$id"

        fun conversationRead(id: Long) = "messages/conversations/$id/read"

        // NOTIF-01 (15 §2.9; the paged list, newest first, is on dev and prod).
        const val NOTIFICATIONS_PAGE = "notifications/page"
        const val NOTIFICATIONS_READ_ALL = "notifications/read-all"

        fun notificationRead(id: Long) = "notifications/$id/read"

        /** NOTIF-04: the owner's answer to a document-access request. */
        fun accessRequestDecision(
            requestId: Long,
            approve: Boolean,
        ) = "document-access-requests/$requestId/${if (approve) "approve" else "reject"}"

        // CARE-01 (15 §2.7).
        const val CARE_PARTNERSHIPS = "care-partnerships"
        const val CARE_PARTNER_SEARCH = "care-partnerships/partners/search"

        fun carePartnership(id: Long) = "care-partnerships/$id"

        fun carePartnershipAction(
            id: Long,
            action: String,
        ) = "care-partnerships/$id/$action"

        fun carePartnershipProgress(id: Long) = "care-partnerships/$id/progress"

        // TASK-01 (15 §2.10; `TASKS` is above).
        const val TASK_TEMPLATES = "tasks/templates"

        fun task(id: Long) = "tasks/$id"

        fun taskCheckIns(id: Long) = "tasks/$id/check-ins"

        fun taskCancel(id: Long) = "tasks/$id/cancel"

        // D-23: a drafted task becomes active, with the doctor's corrections.
        fun taskActivate(id: Long) = "tasks/$id/activate"

        // ANALYTICS-01 (15 §2.3).
        const val ANALYTICS_OVERVIEW = "doctor/analytics/overview"
        const val ANALYTICS_TREND = "doctor/analytics/appointments-trend"
        const val ANALYTICS_TYPES = "doctor/analytics/consultation-types"
        const val ANALYTICS_ENGAGEMENT = "doctor/analytics/engagement"
        const val ANALYTICS_SMS = "doctor/analytics/sms-usage"
        const val PUBLIC_PROFESSIONS = "public/professions"
        const val PUBLIC_CLINICS = "public/clinics"
        const val RESET_PASSWORD = "auth/reset-password"
        const val DOCTOR_ME = "doctors/me"

        // BE-16: the legal pages, the doctor's contract and its PDF.
        const val PUBLIC_LEGAL = "public/legal"
        const val DOCTOR_CONTRACT = "doctors/me/contract"
        const val DOCTOR_CONTRACT_PDF = "doctors/me/contract/pdf"
        const val DOCTOR_LANGUAGE = "doctors/me/language"

        // PUSH-01 (BE-05): this device's FCM token on the doctor's account; removed at sign-out.
        const val DOCTOR_PUSH_TOKENS = "doctors/me/fcm-tokens"

        fun doctorPushToken(token: String) = "$DOCTOR_PUSH_TOKENS/${token.encodeURLPathPart()}"

        // A push to every device of the signed-in doctor (the debug menu's check).
        const val DOCTOR_TEST_PUSH = "doctors/me/test-notification"

        const val PUBLIC_CONFIG = "public/config"
    }

    /**
     * Whether a backend path gets the stored token (backend `SecurityConfig`): only the API under `/api/`, minus its
     * public part: `auth/` except `auth/reset-password` (changing the password while signed in), and `public/`. Files
     * (`/patientdocuments/…`, signed URLs) and `/v3/api-docs` never get it.
     */
    fun needsToken(encodedPath: String): Boolean {
        if (!encodedPath.startsWith("/api/")) return false
        val path = encodedPath.removePrefix("/api/")
        return !((path.startsWith("auth/") && path != Endpoints.RESET_PASSWORD) || path.startsWith("public/"))
    }
}
