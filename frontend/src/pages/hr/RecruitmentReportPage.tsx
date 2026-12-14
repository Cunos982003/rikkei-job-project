import { useAuthStore } from "@/store/useAuthStore";
import RecruitmentReportPage from "@/features/recruitment-report/pages/RecruitmentReportPage";

export default function RecruitmentReportPageWrapper() {
  // const { user } = useAuthStore(); // not used directly; feature page reads from store internally

  return <RecruitmentReportPage />;
}