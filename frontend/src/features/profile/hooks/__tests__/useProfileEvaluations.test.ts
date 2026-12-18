import { describe, expect, it } from "vitest";
import { mapEvaluationDetailToMentorEvaluation } from "../useProfileEvaluations";
import type { EvaluationDetailResponse } from "@/api/endpoints/evaluation.api";

describe("mapEvaluationDetailToMentorEvaluation", () => {
  it("preserves JD_SKILL metadata, jdSkillScores, and computes average score", () => {
    const raw: EvaluationDetailResponse = {
      id: "eval-jd-1",
      templateId: null,
      templateName: null,
      userId: "cand-1",
      mentorId: "mentor-12345678",
      mentorName: "Phạm Minh Đức",
      context: "INTERNSHIP",
      batchId: "IOC-2026-B1",
      periodLabel: "Cuối kỳ",
      averageScore: null,
      interviewRoundId: null,
      status: "SUBMITTED",
      overallComment: "Làm tốt các kỹ năng cốt lõi.",
      submittedAt: "2026-12-18T08:00:00Z",
      createdAt: "2026-12-18T07:00:00Z",
      evaluationMode: "JD_SKILL",
      jobId: "job-1",
      jobTitle: "Backend Java Intern",
      companyName: "Rikkeisoft",
      jobVisibility: "PRIVATE",
      jdSkillScores: [
        {
          id: "js-1",
          jobSkillRef: "ref-1",
          skillId: "s-java",
          skillCode: "JAVA_CORE",
          skillName: "Java Core",
          required: true,
          minScore: 70,
          weight: 2,
          score: 90,
          comment: "Vững OOP",
        },
        {
          id: "js-2",
          jobSkillRef: "ref-2",
          skillId: "s-sql",
          skillCode: "SQL",
          skillName: "SQL",
          required: false,
          minScore: 60,
          weight: 1,
          score: 60,
          comment: null,
        },
      ],
      scores: [],
    };

    const mapped = mapEvaluationDetailToMentorEvaluation(raw);

    expect(mapped.evaluationMode).toBe("JD_SKILL");
    expect(mapped.jobId).toBe("job-1");
    expect(mapped.jobTitle).toBe("Backend Java Intern");
    expect(mapped.companyName).toBe("Rikkeisoft");
    expect(mapped.jobVisibility).toBe("PRIVATE");
    expect(mapped.templateName).toBe("Backend Java Intern");
    expect(mapped.jdSkillScores).toHaveLength(2);
    expect(mapped.jdSkillScores?.[0].skillName).toBe("Java Core");
    expect(mapped.averageScore).toBe(80);
  });
});
