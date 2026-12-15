import { describe, expect, it } from "vitest";
import {
  computeWeightedAverage,
  fiveScaleToScore,
  groupCriteriaByCategory,
  scoreToFiveLevel,
  scoreToFiveScale,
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
});
