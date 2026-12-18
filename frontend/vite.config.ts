import { fileURLToPath, URL } from 'node:url'
import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'
import tailwindcss from '@tailwindcss/vite'
import { sentryVitePlugin } from '@sentry/vite-plugin'

export default defineConfig(({ command, mode }) => {
  const env = {
    ...loadEnv(mode, fileURLToPath(new URL('..', import.meta.url)), ''),
    ...loadEnv(mode, fileURLToPath(new URL('.', import.meta.url)), ''),
    ...process.env,
  }

  const sentryAuthToken = env.SENTRY_AUTH_TOKEN?.trim()
  const sentryOrg = env.SENTRY_ORG?.trim()
  const sentryProject = env.SENTRY_PROJECT?.trim()
  const sentryRelease = env.VITE_APP_RELEASE?.trim() || undefined
  const shouldUploadSourcemaps =
    command === 'build' && Boolean(sentryAuthToken && sentryOrg && sentryProject)

  return {
    plugins: [
      react(),
      tailwindcss(),
      ...(shouldUploadSourcemaps
        ? sentryVitePlugin({
            org: sentryOrg,
            project: sentryProject,
            authToken: sentryAuthToken,
            telemetry: false,
            release: sentryRelease ? { name: sentryRelease } : undefined,
            sourcemaps: {
              delete: true,
            },
          })
        : []),
    ],
    build: {
      sourcemap: 'hidden',
      rolldownOptions: {
        output: {
          codeSplitting: {
            groups: [
              {
                name: 'vendor-react',
                test: /[\\/]node_modules[\\/](react|react-dom|react-router|react-router-dom|scheduler)[\\/]/,
                priority: 30,
              },
              {
                name: 'vendor-sentry',
                test: /[\\/]node_modules[\\/]@sentry[\\/]/,
                priority: 25,
              },
              {
                name: 'vendor-charts',
                test: /[\\/]node_modules[\\/](recharts|d3-.*|victory-vendor|react-is)[\\/]/,
                priority: 20,
              },
              {
                name: 'vendor-query-state',
                test: /[\\/]node_modules[\\/](@tanstack|axios|zustand|zod|react-hook-form|@hookform)[\\/]/,
                priority: 15,
              },
              {
                name: 'vendor-dnd',
                test: /[\\/]node_modules[\\/]@dnd-kit[\\/]/,
                priority: 15,
              },
              {
                name: 'vendor-ui',
                test: /[\\/]node_modules[\\/](lucide-react|sonner|clsx|tailwind-merge|qrcode\.react)[\\/]/,
                priority: 10,
              },
            ],
          },
        },
      },
    },
    resolve: {
      alias: {
        '@': fileURLToPath(new URL('./src', import.meta.url))
      }
    },
    server: {
      port: 5173,
      strictPort: true,
      proxy: {
        // 1. Mock LMS / hệ thống bên ngoài (chỉ dùng cho cổng LMS & xác thực vé SSO)
        '/lms': {
          target: env.VITE_MOCK_API_URL || 'http://localhost:9000',
          changeOrigin: true,
          configure: (proxy) => {
            proxy.on('proxyReq', (proxyReq) => {
              if (env.LMS_SERVICE_KEY) {
                proxyReq.setHeader('X-Service-Key', env.LMS_SERVICE_KEY)
              }
            })
          }
        },
        // 2. Đăng nhập & xác thực -> auth-service (:8081)
        '/api/v1/auth': {
          target: env.VITE_AUTH_SERVICE_URL || env.VITE_GATEWAY_URL || 'http://localhost:8081',
          changeOrigin: true
        },
        // 2.1 Đánh giá Mentor, Kỹ năng, Huy hiệu, Năng lực & Tự đánh giá -> API Gateway (:8080) -> assessment-service (:8084)
        '^/api/v1/profiles/[^/]+/(evaluations|skills|badges|competency)': {
          target: env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        '^/api/v1/profiles/me/(evaluations|skills|self-skills|badges|competency)': {
          target: env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        '/api/v1/me/self-assessment': {
          target: env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        '/api/v1/me/self-assessments': {
          target: env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        '/api/v1/me/skill-comparison': {
          target: env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        // 3. Hồ sơ ứng viên, danh mục ứng viên & kỹ năng -> profile-service (:8082) / assessment-service (:8084 qua Gateway)
        '/api/v1/profiles': {
          target: env.VITE_PROFILE_SERVICE_URL || 'http://localhost:8082',
          changeOrigin: true
        },
        '/api/v1/candidates': {
          target: env.VITE_PROFILE_SERVICE_URL || 'http://localhost:8082',
          changeOrigin: true
        },
        '/api/v1/skills': {
          target: env.VITE_SKILLS_SERVICE_URL || env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        '/api/v1/files': {
          target: env.VITE_PROFILE_SERVICE_URL || 'http://localhost:8082',
          changeOrigin: true
        },
        '/api/v1/staff/profile-reviews': {
          target: env.VITE_PROFILE_SERVICE_URL || 'http://localhost:8082',
          changeOrigin: true
        },
        '/api/v1/staff/profiles': {
          target: env.VITE_PROFILE_SERVICE_URL || 'http://localhost:8082',
          changeOrigin: true
        },
        '/api/v1/staff/sync': {
          target: env.VITE_PROFILE_SERVICE_URL || 'http://localhost:8082',
          changeOrigin: true
        },
        '/api/v1/staff/sync-runs': {
          target: env.VITE_PROFILE_SERVICE_URL || 'http://localhost:8082',
          changeOrigin: true
        },
        '/api/v1/staff/external-records': {
          target: env.VITE_PROFILE_SERVICE_URL || 'http://localhost:8082',
          changeOrigin: true
        },
        // 4. Lịch phỏng vấn doanh nghiệp -> API Gateway (:8080) -> recruitment-service (:8086)
        '/api/v1/companies/me/interviews': {
          target: env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        '/api/v1/companies/me/interview-invitations': {
          target: env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        '/api/v1/companies/me/interview-history': {
          target: env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        // 5. Quản lý Doanh nghiệp & HR -> job-service (:8085)
        '/api/v1/staff/jobs': {
          target: env.VITE_JOB_SERVICE_URL || 'http://localhost:8085',
          changeOrigin: true
        },
        '/api/v1/staff/companies': {
          target: env.VITE_JOB_SERVICE_URL || 'http://localhost:8085',
          changeOrigin: true
        },
        '/api/v1/staff/hr-accounts': {
          target: env.VITE_JOB_SERVICE_URL || 'http://localhost:8085',
          changeOrigin: true
        },
        '/api/v1/companies': {
          target: env.VITE_JOB_SERVICE_URL || 'http://localhost:8085',
          changeOrigin: true
        },
        '^/api/v1/jobs/[^/]+/board(/|\\?|$)': {
          target: env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        '^/api/v1/jobs(?!/[^/?]+/(?:recruit|apply|board))(/|\\?|$)': {
          target: env.VITE_JOB_SERVICE_URL || 'http://localhost:8085',
          changeOrigin: true
        },
        '/api/v1/candidate/saved-jobs': {
          target: env.VITE_JOB_SERVICE_URL || 'http://localhost:8085',
          changeOrigin: true
        },
        // 5.1. Phân hệ Đào tạo bổ sung LMS -> learning-service (:8089), API Gateway (:8080), hoặc Mock Server (:9000)
        '/api/v1/learning': {
          target: env.VITE_LEARNING_SERVICE_URL || env.VITE_GATEWAY_URL || env.VITE_BACKEND_URL || 'http://localhost:8089',
          changeOrigin: true
        },
        '/api/v1/staff/upskilling': {
          target: env.VITE_LEARNING_SERVICE_URL || env.VITE_GATEWAY_URL || env.VITE_BACKEND_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        '/staff/upskilling': {
          target: env.VITE_LEARNING_SERVICE_URL || env.VITE_GATEWAY_URL || env.VITE_BACKEND_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        '/api/v1/hr/interns': {
          target: env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        '/api/v1/staff/placements': {
          target: env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        '/api/v1/hr/applications': {
          target: env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        // 6. Tuyến chung /api/v1 và /api/services -> API Gateway (:8080)
        '/api/services': {
          target: env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        '/api/v1': {
          target: env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        // 6.1. WebSocket phòng phỏng vấn Rikkei Meet -> recruitment-service (:8086)
        '/ws/interviews': {
          target: env.VITE_RECRUITMENT_SERVICE_URL || 'http://localhost:8086',
          ws: true,
          changeOrigin: true
        },
        // 7. Xem ảnh logo tải lên -> job-service (:8085)
        '/uploads': {
          target: env.VITE_JOB_SERVICE_URL || 'http://localhost:8085',
          changeOrigin: true
        },
        // 8. AI Career -> API Gateway (:8080) -> ai_career_service (:8090)
        '/ai-career': {
          target: env.VITE_AI_CAREER_URL || env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        '/me/job-recommendations': {
          target: env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
        '/me/conversations': {
          target: env.VITE_AI_CAREER_URL || env.VITE_GATEWAY_URL || 'http://localhost:8080',
          changeOrigin: true
        },
      }
    }
  }
})