import { useAuthStore } from "@/store/useAuthStore";
import RecruitmentReportPage from "@/features/recruitment-report/pages/RecruitmentReportPage";

export default function RecruitmentReportPageWrapper() {
  const { user } = useAuthStore();

  // Pass user role to the feature page if needed for any HR-specific logic
  // The feature page already reads from useAuthStore internally

  return <RecruitmentReportPage />;
}