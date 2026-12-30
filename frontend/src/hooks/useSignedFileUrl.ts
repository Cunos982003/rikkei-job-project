import { useEffect, useMemo, useState } from "react";
import { getAccessToken, getCurrentUserId, resolveAssetUrl } from "../api/client";
import { profileApi } from "../api/endpoints/profile.api";

interface CachedSignedUrl {
  signedUrl: string;
  expiresAt: number;
}

const TTL_SAFETY_BUFFER_MS = 60_000;
const DEFAULT_CACHE_TTL_MS = 10 * 60_000;

const signedUrlCache = new Map<string, CachedSignedUrl>();
const inFlightSigns = new Map<string, Promise<string>>();

function getAuthScope(): string {
  return getCurrentUserId() || (getAccessToken() ? "auth" : "anon");
}

function hasAuthenticatedSession(): boolean {
  return Boolean(getAccessToken() || getCurrentUserId());
}

export function extractSignableProfileFilePath(rawUrl?: string | null): string | null {
  if (!rawUrl) return null;
  const trimmed = rawUrl.trim();
  if (!trimmed || trimmed.startsWith("data:") || trimmed.startsWith("blob:")) {
    return null;
  }

  let pathname = trimmed;
  let search = "";

  if (/^https?:\/\//i.test(trimmed)) {
    try {
      const parsed = new URL(trimmed);
      pathname = parsed.pathname;
      search = parsed.search;
    } catch {
      return null;
    }
  } else {
    const qIndex = trimmed.indexOf("?");
    if (qIndex >= 0) {
      pathname = trimmed.slice(0, qIndex);
      search = trimmed.slice(qIndex);
    }
    if (!pathname.startsWith("/")) {
      pathname = `/${pathname}`;
    }
  }

  if (!pathname.startsWith("/api/v1/files/") && !pathname.startsWith("/files/")) {
    return null;
  }
  if (pathname === "/api/v1/files/sign" || pathname === "/files/sign") {
    return null;
  }

  if (search) {
    const params = new URLSearchParams(search);
    if (params.has("exp") && params.has("sig")) {
      return null;
    }
  }

  return pathname;
}

function parseSignedExpiryMs(signedUrl: string): number {
  const qIndex = signedUrl.indexOf("?");
  if (qIndex >= 0) {
    const params = new URLSearchParams(signedUrl.slice(qIndex));
    const expSec = Number(params.get("exp"));
    if (Number.isFinite(expSec) && expSec > 0) {
      return expSec * 1000 - TTL_SAFETY_BUFFER_MS;
    }
  }
  return Date.now() + DEFAULT_CACHE_TTL_MS;
}

function getValidCachedSignedUrl(cacheKey: string): string | null {
  const cached = signedUrlCache.get(cacheKey);
  if (!cached) return null;
  if (cached.expiresAt <= Date.now()) {
    signedUrlCache.delete(cacheKey);
    return null;
  }
  return cached.signedUrl;
}

export function registerSignedFileUrl(
  rawUrl?: string | null,
  signedUrl?: string | null
): void {
  const signablePath = extractSignableProfileFilePath(rawUrl);
  if (!signablePath || !signedUrl || !signedUrl.trim()) {
    return;
  }
  const cacheKey = `${getAuthScope()}|${signablePath}`;
  signedUrlCache.set(cacheKey, {
    signedUrl: signedUrl.trim(),
    expiresAt: parseSignedExpiryMs(signedUrl.trim()),
  });
}

export function clearSignedFileUrlCache(): void {
  signedUrlCache.clear();
  inFlightSigns.clear();
}

export async function resolveSignedFileUrl(rawUrl?: string | null): Promise<string> {
  if (!rawUrl) return "";
  const signablePath = extractSignableProfileFilePath(rawUrl);
  if (!signablePath) {
    return resolveAssetUrl(rawUrl);
  }
  if (!hasAuthenticatedSession()) {
    return resolveAssetUrl(rawUrl);
  }

  const scope = getAuthScope();
  const cacheKey = `${scope}|${signablePath}`;
  const cached = getValidCachedSignedUrl(cacheKey);
  if (cached) {
    return resolveAssetUrl(cached);
  }

  let promise = inFlightSigns.get(cacheKey);
  if (!promise) {
    promise = profileApi
      .signFileUrl(signablePath)
      .then((res) => {
        const signed = res?.data?.url?.trim();
        if (signed) {
          signedUrlCache.set(cacheKey, {
            signedUrl: signed,
            expiresAt: parseSignedExpiryMs(signed),
          });
          return resolveAssetUrl(signed);
        }
        return resolveAssetUrl(rawUrl);
      })
      .catch(() => resolveAssetUrl(rawUrl))
      .finally(() => {
        inFlightSigns.delete(cacheKey);
      });
    inFlightSigns.set(cacheKey, promise);
  }

  return promise;
}

export function useSignedFileUrl(rawUrl?: string | null): string {
  const signablePath = useMemo(() => extractSignableProfileFilePath(rawUrl), [rawUrl]);
  const hasAuth = hasAuthenticatedSession();
  const scope = hasAuth ? getAuthScope() : "anon";
  const cacheKey = signablePath ? `${scope}|${signablePath}` : "";

  const immediateSrc = useMemo(() => {
    if (!rawUrl) return "";
    if (!signablePath) {
      return resolveAssetUrl(rawUrl);
    }
    if (!hasAuth) {
      return resolveAssetUrl(rawUrl);
    }
    const cached = getValidCachedSignedUrl(cacheKey);
    return cached ? resolveAssetUrl(cached) : "";
  }, [rawUrl, signablePath, hasAuth, cacheKey]);

  const [resolvedState, setResolvedState] = useState<{ key: string; url: string } | null>(null);

  useEffect(() => {
    if (!rawUrl || !signablePath || !hasAuth) {
      return;
    }
    if (getValidCachedSignedUrl(cacheKey)) {
      return;
    }

    let cancelled = false;
    void resolveSignedFileUrl(rawUrl).then((resolved) => {
      if (!cancelled) {
        setResolvedState({ key: cacheKey, url: resolved });
      }
    });

    return () => {
      cancelled = true;
    };
  }, [rawUrl, signablePath, hasAuth, cacheKey]);

  if (immediateSrc) {
    return immediateSrc;
  }
  if (resolvedState && resolvedState.key === cacheKey) {
    return resolvedState.url;
  }
  return "";
}
