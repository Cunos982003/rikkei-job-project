import { api } from "../client";
import type { ApiResponse } from "../types/api";

/**
 * Một kỹ năng trong khung đánh giá DG-01.
 */
export interface AssessmentSkill {
  skillId: string;
  skillName: string;
  description?: string | null;
}

/**
 * Khung tiêu chí tự đánh giá.
 */
export interface SelfAssessmentTemplate {
  templateId: string;
  name: string;
  skills: AssessmentSkill[];
}

/**
 * Một dòng điểm tự đánh giá.
 */
export interface SelfAssessmentScoreRequest {
  skillId: string;
  score: number;
  note?: string;
}

/**
 * Request gửi bản tự đánh giá.
 */
export interface SelfAssessmentRequest {
  templateId: string;
  scores: SelfAssessmentScoreRequest[];
}

export interface SelfAssessmentScoreItem {
  skillId: string;
  skillName: string;
  score: number;
  note?: string | null;
}

export interface SelfAssessmentSubmitResult {
  id: string;
  templateId: string;
  templateName: string;
  submittedAt: string;
  nextAllowedAt: string;
  scores: SelfAssessmentScoreItem[];
}

/**
 * Trạng thái so sánh.
 */
export type ComparisonFlag = "OVER" | "UNDER" | "MATCH" | "NO_DATA";

/**
 * Một kỹ năng trong kết quả so sánh.
 */
export interface SkillComparisonItem {
  skillId: string;
  skillName: string;
  measured: number | null;
  self: number | null;
  gap: number | null;
  flag: ComparisonFlag;
  note?: string | null;
}

/**
 * DG-02 API
 */
export const selfAssessmentApi = {
  /**
   * Lấy khung tiêu chí DG-01 theo vị trí mục tiêu (DT-01) hoặc mẫu mặc định.
   */
  getTemplate(): Promise<ApiResponse<SelfAssessmentTemplate>> {
    return api.get<SelfAssessmentTemplate>("/me/self-assessment/template", {
      silentError: true,
    });
  },

  /**
   * Gửi bản tự đánh giá (tối đa 1 lần mỗi 7 ngày, vi phạm trả 409).
   */
  submit(
    data: SelfAssessmentRequest
  ): Promise<ApiResponse<SelfAssessmentSubmitResult>> {
    return api.post<SelfAssessmentSubmitResult>("/me/self-assessments", data, {
      silentError: true,
    });
  },

  /**
   * Lấy dữ liệu so sánh giữa điểm tự đánh giá và điểm đo thực tế.
   */
  getComparison(): Promise<ApiResponse<SkillComparisonItem[]>> {
    return api.get<SkillComparisonItem[]>("/me/skill-comparison", {
      silentError: true,
    });
  },
};
