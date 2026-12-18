package com.example.notificationservice.service;

import com.example.notificationservice.entity.Notification;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Matches unread in-app notifications against the frontend route the user just
 * opened directly (without clicking through the notification dropdown).
 */
public final class NotificationContextMatcher {

    private static final Pattern UUID_PATTERN = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern NUMERIC_ID_SEGMENT = Pattern.compile("^\\d+$");

    private static final Set<String> IGNORED_PATHS = Set.of(
            "/",
            "/login",
            "/reset-password",
            "/unauthorized",
            "/notifications",
            "/profile"
    );

    private static final Set<String> ENTITY_QUERY_KEYS = Set.of(
            "id",
            "jobid",
            "proposalid",
            "complaintid",
            "recruitmentid",
            "applicationid",
            "evaluationid",
            "offerid",
            "interviewid",
            "batchid",
            "reportid",
            "scheduleid",
            "roundid",
            "invitationid"
    );

    private NotificationContextMatcher() {
    }

    public static boolean isTrackablePath(String rawPath) {
        ParsedRoute parsed = parseRoute(rawPath, null);
        if (parsed == null || parsed.path.isEmpty()) {
            return false;
        }
        if (IGNORED_PATHS.contains(parsed.path)) {
            return false;
        }
        return !parsed.path.startsWith("/notifications/");
    }

    public static boolean matches(Notification notification, String currentPath, String currentSearch) {
        if (notification == null || notification.getActionUrl() == null || notification.getActionUrl().isBlank()) {
            return false;
        }
        ParsedRoute current = parseRoute(currentPath, currentSearch);
        if (current == null || !isTrackablePath(current.path)) {
            return false;
        }
        ParsedRoute target = parseRoute(notification.getActionUrl(), null);
        if (target == null || target.path.isEmpty()) {
            return false;
        }

        // Rule 1: Exact canonical path match (respecting entity-scoped query params if present)
        if (current.path.equals(target.path) && queryCompatible(current.queryParams, target.queryParams)) {
            return true;
        }

        // Rule 2: Entity detail sub-route (e.g., target=/hr/jobs/<uuid>, current=/hr/jobs/<uuid>/edit or /board)
        if (containsEntityIdSegment(target.path) && current.path.startsWith(target.path + "/")) {
            return true;
        }

        // Rule 3: Notification targets parent list route (e.g. /staff/jobs) with metadata referencing current entity ID
        if (isParentPath(target.path, current.path)) {
            Set<String> currentIds = extractEntityIds(current.path, current.queryParams);
            if (!currentIds.isEmpty() && metadataReferencesAnyId(notification.getMetadata(), currentIds)) {
                return true;
            }
        }

        // Rule 4: Candidate application detail notification (/candidate/applications/<id>)
        // has no separate detail route in frontend AppRoutes; opening /candidate/recruitments covers it.
        if ("/candidate/recruitments".equals(current.path)
                && (target.path.startsWith("/candidate/applications/")
                        || target.path.startsWith("/candidate/recruitments/"))) {
            return true;
        }

        // Rule 5: Mentor evaluation form notification (/mentor/evaluations/create)
        // is surfaced inside Mentor's /mentor/evaluations hub as well.
        if ("/mentor/evaluations".equals(current.path) && "/mentor/evaluations/create".equals(target.path)) {
            return true;
        }

        // Rule 6: Candidate profile sub-tabs (/profile/skills, /profile/internships) cover /candidate/profile
        if (("/profile/skills".equals(current.path) || "/profile/internships".equals(current.path))
                && "/candidate/profile".equals(target.path)) {
            return true;
        }

        // Rule 7: HR sibling interview tabs (/hr/interview-invitations, /hr/interview-history) cover /hr/interviews
        if (("/hr/interview-invitations".equals(current.path) || "/hr/interview-history".equals(current.path))
                && "/hr/interviews".equals(target.path)) {
            return true;
        }

        return false;
    }

    static ParsedRoute parseRoute(String rawPath, String rawSearch) {
        if (rawPath == null || rawPath.isBlank()) {
            return null;
        }
        String candidate = rawPath.trim();
        int hashIdx = candidate.indexOf('#');
        if (hashIdx >= 0) {
            candidate = candidate.substring(0, hashIdx);
        }

        String pathPart = candidate;
        String queryPart = "";

        if (candidate.startsWith("http://") || candidate.startsWith("https://")) {
            try {
                URI uri = URI.create(candidate);
                pathPart = uri.getPath() != null ? uri.getPath() : "";
                queryPart = uri.getRawQuery() != null ? uri.getRawQuery() : "";
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        } else {
            int qIdx = candidate.indexOf('?');
            if (qIdx >= 0) {
                pathPart = candidate.substring(0, qIdx);
                queryPart = candidate.substring(qIdx + 1);
            }
        }

        if (rawSearch != null && !rawSearch.isBlank()) {
            String extra = rawSearch.trim();
            if (extra.startsWith("?")) {
                extra = extra.substring(1);
            }
            if (!extra.isEmpty()) {
                queryPart = queryPart.isEmpty() ? extra : queryPart + "&" + extra;
            }
        }

        String normalizedPath = normalizePath(pathPart);
        if (normalizedPath.isEmpty()) {
            return null;
        }
        String canonicalPath = canonicalizeAlias(normalizedPath);
        return new ParsedRoute(canonicalPath, parseQueryParams(queryPart));
    }

    private static String normalizePath(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String p = raw.trim().replace('\\', '/');
        if (!p.startsWith("/")) {
            p = "/" + p;
        }
        p = p.replaceAll("/+", "/");
        if (p.length() > 1 && p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p.toLowerCase(Locale.ROOT);
    }

    private static String canonicalizeAlias(String path) {
        if ("/profile/evaluations".equals(path)) {
            return "/candidate/evaluations";
        }
        if ("/candidate/applications".equals(path)) {
            return "/candidate/recruitments";
        }
        if ("/staff/unlock-contacts".equals(path)) {
            return "/staff/contact-requests";
        }
        if ("/candidate/interview-practice".equals(path) || "/candidate/interview-practices".equals(path)) {
            return "/candidate/career/interviews";
        }
        if (path.startsWith("/candidate/interview-practice/")) {
            return "/candidate/career/interviews/" + path.substring("/candidate/interview-practice/".length());
        }
        if (path.startsWith("/hr/recruitments/")) {
            return "/hr/applications/" + path.substring("/hr/recruitments/".length());
        }
        return path;
    }

    private static Map<String, String> parseQueryParams(String query) {
        if (query == null || query.isBlank()) {
            return Collections.emptyMap();
        }
        Map<String, String> params = new LinkedHashMap<>();
        for (String pair : query.split("&")) {
            if (pair.isBlank()) {
                continue;
            }
            int eq = pair.indexOf('=');
            String key = eq >= 0 ? pair.substring(0, eq) : pair;
            String val = eq >= 0 ? pair.substring(eq + 1) : "";
            String decodedKey = urlDecode(key).trim().toLowerCase(Locale.ROOT);
            String decodedVal = urlDecode(val).trim().toLowerCase(Locale.ROOT);
            if (!decodedKey.isEmpty() && !decodedVal.isEmpty()) {
                params.put(decodedKey, decodedVal);
            }
        }
        return params;
    }

    private static String urlDecode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return value;
        }
    }

    private static boolean queryCompatible(Map<String, String> currentParams, Map<String, String> targetParams) {
        if (targetParams.isEmpty()) {
            return true;
        }
        for (Map.Entry<String, String> entry : targetParams.entrySet()) {
            String key = entry.getKey();
            if (!ENTITY_QUERY_KEYS.contains(key)) {
                continue;
            }
            String currentVal = currentParams.get(key);
            if (currentVal != null && !currentVal.equals(entry.getValue())) {
                return false;
            }
        }
        return true;
    }

    private static boolean containsEntityIdSegment(String path) {
        if (UUID_PATTERN.matcher(path).find()) {
            return true;
        }
        for (String segment : path.split("/")) {
            if (!segment.isEmpty() && NUMERIC_ID_SEGMENT.matcher(segment).matches()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isParentPath(String parentCandidate, String childPath) {
        if (parentCandidate.length() <= 1 || parentCandidate.equals(childPath)) {
            return false;
        }
        return childPath.startsWith(parentCandidate + "/");
    }

    private static Set<String> extractEntityIds(String path, Map<String, String> queryParams) {
        Set<String> ids = new LinkedHashSet<>();
        Matcher uuidMatcher = UUID_PATTERN.matcher(path);
        while (uuidMatcher.find()) {
            ids.add(uuidMatcher.group().toLowerCase(Locale.ROOT));
        }
        for (String segment : path.split("/")) {
            if (!segment.isEmpty() && NUMERIC_ID_SEGMENT.matcher(segment).matches()) {
                ids.add(segment);
            }
        }
        for (Map.Entry<String, String> entry : queryParams.entrySet()) {
            if (ENTITY_QUERY_KEYS.contains(entry.getKey())) {
                ids.add(entry.getValue());
            }
        }
        return ids;
    }

    private static boolean metadataReferencesAnyId(String metadata, Set<String> entityIds) {
        if (metadata == null || metadata.isBlank() || entityIds.isEmpty()) {
            return false;
        }
        String lowerMeta = metadata.toLowerCase(Locale.ROOT);
        for (String id : entityIds) {
            if (id.isEmpty()) {
                continue;
            }
            if (UUID_PATTERN.matcher(id).matches()) {
                if (lowerMeta.contains(id)) {
                    return true;
                }
            } else {
                // For numeric IDs, require JSON value boundary to avoid partial substring matches
                if (lowerMeta.contains("\"" + id + "\"")
                        || lowerMeta.contains(":" + id + ",")
                        || lowerMeta.contains(":" + id + "}")
                        || lowerMeta.contains(": " + id + ",")
                        || lowerMeta.contains(": " + id + "}")) {
                    return true;
                }
            }
        }
        return false;
    }

    record ParsedRoute(String path, Map<String, String> queryParams) {
    }
}
