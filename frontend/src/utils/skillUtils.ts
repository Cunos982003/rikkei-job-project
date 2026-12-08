const UUID_REGEX = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

const CANONICAL_SKILL_ALIASES: Record<string, string> = {
  "skl-01": "JAVA_CORE",
  "java": "JAVA_CORE",
  "java_core": "JAVA_CORE",
  "java core": "JAVA_CORE",
  "skl-02": "SPRING_BOOT",
  "spring_boot": "SPRING_BOOT",
  "spring boot": "SPRING_BOOT",
  "skl-03": "SQL",
  "sql": "SQL",
  "skl-04": "GIT",
  "git": "GIT",
  "skl-05": "REST_API",
  "rest_api": "REST_API",
  "rest api": "REST_API",
  "restful api": "REST_API",
  "skl-06": "HTML_CSS",
  "html_css": "HTML_CSS",
  "html/css": "HTML_CSS",
  "skl-07": "JAVASCRIPT",
  "javascript": "JAVASCRIPT",
  "skl-08": "REACT",
  "react": "REACT",
  "reactjs": "REACT",
  "skl-09": "TYPESCRIPT",
  "typescript": "TYPESCRIPT",
  "skl-10": "DOCKER",
  "docker": "DOCKER",
  "skl-11": "ENGLISH",
  "tiếng anh": "ENGLISH",
  "english": "ENGLISH",
  "skl-12": "PYTHON",
  "python": "PYTHON",
  "skl-13": "MICROSERVICES",
  "microservices": "MICROSERVICES",
  "skl-14": "REDIS",
  "redis": "REDIS",
  "skl-15": "APACHE_KAFKA",
  "apache_kafka": "APACHE_KAFKA",
  "apache kafka": "APACHE_KAFKA",
  "kafka": "APACHE_KAFKA",
  "skl-16": "TESTING",
  "unit testing": "TESTING",
  "testing": "TESTING",
  "skl-17": "CI_CD",
  "ci/cd": "CI_CD",
  "ci_cd": "CI_CD",
  "skl-18": "LINUX_BASH",
  "linux_bash": "LINUX_BASH",
  "linux / bash": "LINUX_BASH",
  "linux & bash": "LINUX_BASH",
  "linux": "LINUX_BASH",
  "skl-19": "TAILWIND_CSS",
  "tailwind_css": "TAILWIND_CSS",
  "tailwind css": "TAILWIND_CSS",
  "tailwind": "TAILWIND_CSS",
  "skl-20": "TEAMWORK",
  "làm việc nhóm": "TEAMWORK",
  "teamwork": "TEAMWORK",
  "agile": "AGILE",
  "agile/scrum": "AGILE",
  "node.js": "NODEJS",
  "nodejs": "NODEJS",
  "next.js": "NEXTJS",
  "nextjs": "NEXTJS",
  "vue.js": "VUEJS",
  "vuejs": "VUEJS",
  "aws cloud": "AWS",
  "aws": "AWS",
  "tiếng nhật (jlpt)": "JAPANESE",
  "japanese": "JAPANESE",
};

/**
 * Helper chuẩn hóa mã kỹ năng (Skill Code) theo danh mục hệ thống
 */
export function toCanonicalSkillCode(rawName?: string, rawCodeOrId?: string): string {
  const nonUuidCandidates = [rawCodeOrId, rawName]
    .filter((value): value is string => Boolean(value && value.trim()))
    .filter((value) => !UUID_REGEX.test(value.trim()));

  for (const candidate of nonUuidCandidates) {
    const mapped = CANONICAL_SKILL_ALIASES[candidate.trim().toLowerCase()];
    if (mapped) {
      return mapped;
    }
  }

  const primary = nonUuidCandidates[0] || rawName || rawCodeOrId || "SKILL";
  return primary
    .trim()
    .toUpperCase()
    .replace(/[^A-Z0-9]+/g, "_")
    .replace(/^_+|_+$/g, "") || "SKILL";
}

