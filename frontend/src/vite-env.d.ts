/// <reference types="vite/client" />

interface ImportMetaEnv {
  readonly VITE_API_BASE_URL?: string;
  readonly VITE_AI_CAREER_BASE_URL?: string;
  readonly VITE_BACKEND_URL?: string;
  readonly VITE_GATEWAY_URL?: string;
  readonly VITE_LMS_BASE_URL?: string;
  readonly VITE_LMS_PORTAL_URL?: string;
  readonly VITE_MOCK_API_URL?: string;
  readonly VITE_RECRUITMENT_WS_URL?: string;
  readonly VITE_SENTRY_DSN?: string;
  readonly VITE_SENTRY_ENVIRONMENT?: string;
  readonly VITE_APP_RELEASE?: string;
  readonly VITE_SENTRY_TRACES_SAMPLE_RATE?: string;
  readonly VITE_ENABLE_RUM_TEST?: string;
}

interface ImportMeta {
  readonly env: ImportMetaEnv;
}
