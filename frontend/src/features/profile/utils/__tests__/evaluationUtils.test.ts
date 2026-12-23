import { describe, expect, it } from "vitest";
import {
  computeWeightedAverage,
  fiveScaleToScore,
  getInternshipPeriodStatusMeta,
  groupCriteriaByCategory,
  scoreToFiveLevel,
  scoreToFiveScale,
  sortMentorEvaluationTasks,
} from "../evaluationUtils";

describe("evaluationUtils", () => {
  it("converts 1-5 rating levels to 0-100 scale and back", () => {
    expect(fiveScaleToScore(1)).toBe(20);
    expect(fiveScaleToScore(3)).toBe(60);
    expect(fiveScaleToScore(5)).toBe(100);

    expect(scoreToFiveScale(80)).toBe(4);
    expect(scoreToFiveScale(95)).toBe(4.75);
    expect(scoreToFiveScale(120)).toBe(5);
    expect(scoreToFiveScale(-10)).toBe(0);

    expect(scoreToFiveLevel(90)).toBe(5);
    expect(scoreToFiveLevel(75)).toBe(4);
    expect(scoreToFiveLevel(60)).toBe(3);
    expect(scoreToFiveLevel(35)).toBe(2);
    expect(scoreToFiveLevel(20)).toBe(1);
  });

  it("computes weighted and unweighted averages cleanly", () => {
    expect(computeWeightedAverage([])).toBeNull();
    expect(computeWeightedAverage([{ score: undefined, weight: 20 }])).toBeNull();

    expect(
      computeWeightedAverage([
        { score: 80, weight: 60 },
        { score: 100, weight: 40 },
      ])
    ).toBe(88);

    expect(
      computeWeightedAverage([
        { score: 70 },
        { score: 90 },
      ])
    ).toBe(80);
  });

  it("groups criteria by standard 4-category order first, then custom categories", () => {
    const grouped = groupCriteriaByCategory([
      { id: "1", category: "Thái độ làm việc" },
      { id: "2", category: "Khác" },
      { id: "3", category: "Kiến thức chuyên môn" },
      { id: "4", category: "Kỹ năng mềm" },
      { id: "5", category: "Kỹ năng thực hành" },
      { id: "6", category: null },
    ]);

    expect(grouped.map((g) => g.category)).toEqual([
      "Kiến thức chuyên môn",
      "Kỹ năng thực hành",
      "Kỹ năng mềm",
      "Thái độ làm việc",
      "Khác",
      "Tiêu chí đánh giá",
    ]);
    expect(grouped[0].items.map((x) => x.id)).toEqual(["3"]);
  });

  it("normalizes internship period statuses to Vietnamese labels", () => {
    const fixedNow = new Date(2026, 11, 22);
    expect(
      getInternshipPeriodStatusMeta({ context: "INTERVIEW", internshipStatus: null, deadline: null }, fixedNow)
    ).toMatchObject({ category: "NONE", label: "—" });

    expect(
      getInternshipPeriodStatusMeta(
        { context: "INTERNSHIP", internshipStatus: "COMPLETED", deadline: "2027-01-09" },
        fixedNow
      )
    ).toMatchObject({ category: "ENDED", label: "Đã kết thúc" });

    expect(
      getInternshipPeriodStatusMeta(
        { context: "INTERNSHIP", internshipStatus: "CLOSED", deadline: "2026-12-01" },
        fixedNow
      )
    ).toMatchObject({ category: "ENDED", label: "Đã kết thúc" });

    expect(
      getInternshipPeriodStatusMeta(
        { context: "INTERNSHIP", internshipStatus: "ACTIVE", deadline: "2027-01-09" },
        fixedNow
      )
    ).toMatchObject({ category: "ACTIVE", label: "Đang thực tập", isOverdueEndDate: false });

    expect(
      getInternshipPeriodStatusMeta(
        { context: "INTERNSHIP", internshipStatus: "ACTIVE", deadline: "2026-12-20" },
        fixedNow
      )
    ).toMatchObject({
      category: "ACTIVE",
      label: "Đang thực tập (Quá hạn dự kiến)",
      isOverdueEndDate: true,
    });
  });

  it("sorts mentor tasks across columns and keeps nulls at the bottom", () => {
    const fixedNow = new Date(2026, 11, 22);
    const tasks = [
      {
        taskKey: "1",
        context: "INTERNSHIP",
        candidateName: "Nguyễn Văn An",
        batchOrRoundName: "Đợt 2",
        deadline: null,
        status: "SUBMITTED",
        averageScore: null,
        internshipStatus: "COMPLETED",
      },
      {
        taskKey: "2",
        context: "INTERNSHIP",
        candidateName: "Đào Thị Xuân",
        batchOrRoundName: "Đợt 1",
        deadline: "2026-12-30",
        status: "PENDING",
        averageScore: 88,
        internshipStatus: "ACTIVE",
      },
      {
        taskKey: "3",
        context: "INTERVIEW",
        candidateName: "Bùi Thị Khánh",
        batchOrRoundName: "Vòng 1",
        deadline: "2026-12-25",
        status: "DRAFT",
        averageScore: 72,
        internshipStatus: null,
      },
    ];

    expect(sortMentorEvaluationTasks(tasks, "candidateName", "asc", fixedNow).map((t) => t.taskKey)).toEqual([
      "3",
      "2",
      "1",
    ]);
    expect(sortMentorEvaluationTasks(tasks, "averageScore", "desc", fixedNow).map((t) => t.taskKey)).toEqual([
      "2",
      "3",
      "1",
    ]);
    expect(sortMentorEvaluationTasks(tasks, "deadline", "asc", fixedNow).map((t) => t.taskKey)).toEqual([
      "3",
      "2",
      "1",
    ]);
    expect(sortMentorEvaluationTasks(tasks, "internshipStatus", "asc", fixedNow).map((t) => t.taskKey)).toEqual([
      "2",
      "1",
      "3",
    ]);
  });
});
