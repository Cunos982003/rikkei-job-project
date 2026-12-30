import { useState, useCallback, useEffect } from "react";
import { Upload, X, Check, Loader2 } from "lucide-react";
import { cn } from "../../utils/cn";
import { profileApi, updateCV } from "../../api/endpoints/profile.api";
import { registerSignedFileUrl, useSignedFileUrl } from "../../hooks/useSignedFileUrl";
import { toast } from "sonner";
import { shouldToastInCatch } from "@/utils/jobSafety";

const MAX_UPLOAD_BYTES = 5 * 1024 * 1024;
const CUSTOM_AVATAR_STORAGE_PREFIX = "rikkei_cv_custom_avatar_";

function getStoredCustomAvatar(cvId?: string): string {
  if (!cvId) return "";
  try {
    return localStorage.getItem(`${CUSTOM_AVATAR_STORAGE_PREFIX}${cvId}`) || "";
  } catch {
    return "";
  }
}

function setStoredCustomAvatar(cvId: string | undefined, url: string) {
  if (!cvId) return;
  try {
    if (url) {
      localStorage.setItem(`${CUSTOM_AVATAR_STORAGE_PREFIX}${cvId}`, url);
    } else {
      localStorage.removeItem(`${CUSTOM_AVATAR_STORAGE_PREFIX}${cvId}`);
    }
  } catch {
    // Ignore storage quota / privacy mode errors
  }
}

function getInitials(name?: string): string {
  if (!name?.trim()) return "CV";
  const parts = name.trim().split(/\s+/);
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}

export type CVAvatarChangeMode = "profile" | "custom" | "remove";

interface CVAvatarEditorProps {
  /** Active CV ID being edited */
  cvId?: string;
  /** Current avatar URL displayed on this CV */
  currentAvatarUrl?: string;
  /** Whether this CV is currently using a custom uploaded avatar instead of profile avatar */
  isUsingCustomAvatar?: boolean;
  /** User's full name for initials fallback */
  fullName?: string;
  /** Callback when avatar changes - should update local state and refresh preview */
  onAvatarChange: (newAvatarUrl: string, mode: CVAvatarChangeMode) => void;
}

export function CVAvatarEditor({
  cvId,
  currentAvatarUrl,
  isUsingCustomAvatar = false,
  fullName,
  onAvatarChange,
}: CVAvatarEditorProps) {
  const [uploadErrorState, setUploadErrorState] = useState<{
    url: string | undefined;
    message: string | null;
  } | null>(null);
  const uploadError =
    uploadErrorState && uploadErrorState.url === currentAvatarUrl
      ? uploadErrorState.message
      : null;
  const setUploadError = useCallback(
    (message: string | null) => {
      setUploadErrorState(message === null ? null : { url: currentAvatarUrl, message });
    },
    [currentAvatarUrl]
  );

  const [isSyncingProfileAvatar, setIsSyncingProfileAvatar] = useState(false);
  const [isUploading, setIsUploading] = useState(false);
  const [customAvatarOverride, setCustomAvatarOverride] = useState<{
    cvId: string | undefined;
    url: string;
  } | null>(null);

  const savedCustomAvatarUrl =
    isUsingCustomAvatar && currentAvatarUrl
      ? currentAvatarUrl
      : customAvatarOverride && customAvatarOverride.cvId === cvId
        ? customAvatarOverride.url
        : getStoredCustomAvatar(cvId);

  const updateSavedCustomAvatar = useCallback(
    (url: string) => {
      setCustomAvatarOverride({ cvId, url });
      setStoredCustomAvatar(cvId, url);
    },
    [cvId]
  );

  // Sync custom uploaded avatar into localStorage when viewing a CV that uses an override
  useEffect(() => {
    if (isUsingCustomAvatar && currentAvatarUrl) {
      setStoredCustomAvatar(cvId, currentAvatarUrl);
    }
  }, [cvId, isUsingCustomAvatar, currentAvatarUrl]);

  const isProfileAvatarActive = !isUsingCustomAvatar && Boolean(currentAvatarUrl);
  const currentAvatarSrc = useSignedFileUrl(currentAvatarUrl);
  const initials = getInitials(fullName);

  const handleUpload = useCallback(async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (!file) return;

    if (file.size > MAX_UPLOAD_BYTES) {
      toast.error("Ảnh không được vượt quá 5MB.");
      return;
    }
    const validTypes = ["image/jpeg", "image/png", "image/webp"];
    if (!validTypes.includes(file.type)) {
      toast.error("Chỉ chấp nhận file JPG, PNG, WebP.");
      return;
    }

    setUploadError(null);
    setIsUploading(true);

    try {
      // Process image: resize to max 800px, convert to PNG
      let uploadTarget: File = file;
      try {
        const bitmap = await createImageBitmap(file);
        const maxSide = 800;
        const scale = Math.min(1, maxSide / Math.max(bitmap.width, bitmap.height));
        const canvas = document.createElement("canvas");
        canvas.width = Math.max(1, Math.round(bitmap.width * scale));
        canvas.height = Math.max(1, Math.round(bitmap.height * scale));
        const ctx = canvas.getContext("2d");
        if (ctx) {
          ctx.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
          const blob = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, "image/png"));
          if (blob) {
            uploadTarget = new File([blob], "avatar.png", { type: "image/png" });
          }
        }
        bitmap.close();
      } catch {
        // Fallback to original file
      }

      if (uploadTarget.size > 2 * 1024 * 1024) {
        setUploadError("Ảnh đại diện vượt quá dung lượng cho phép (tối đa 2MB).");
        toast.error("Ảnh đại diện vượt quá dung lượng cho phép (tối đa 2MB).");
        return;
      }

      const res = await profileApi.uploadFile(uploadTarget, "avatar");
      const uploadedUrl = res.data?.url;
      if (uploadedUrl) {
        registerSignedFileUrl(uploadedUrl, res.data?.signedUrl);
        if (cvId) {
          // Save avatar override on this CV only so Thông tin cá nhân avatar stays intact
          await updateCV(cvId, { headerOverride: { avatarUrl: uploadedUrl } });
        } else {
          await profileApi.updateMyProfile({ avatarUrl: uploadedUrl });
        }
        updateSavedCustomAvatar(uploadedUrl);
        onAvatarChange(uploadedUrl, "custom");
        toast.success("Đã cập nhật ảnh đại diện tải lên cho CV");
      }
    } catch (err: unknown) {
      const apiErr = err as { response?: { data?: { message?: string } } };
      const msg = apiErr?.response?.data?.message || "Không thể tải ảnh lên (chỉ hỗ trợ JPG, PNG, WebP).";
      setUploadError(msg);
      if (shouldToastInCatch(err)) {
        toast.error(msg);
      }
    } finally {
      setIsUploading(false);
    }
  }, [cvId, onAvatarChange, setUploadError, updateSavedCustomAvatar]);

  const handleToggleProfileAvatar = useCallback(async () => {
    setIsSyncingProfileAvatar(true);
    setUploadError(null);
    try {
      if (isProfileAvatarActive) {
        // Currently ON -> toggle OFF and restore previously uploaded custom avatar (if any)
        const fallbackCustomUrl = savedCustomAvatarUrl || getStoredCustomAvatar(cvId);
        if (cvId) {
          await updateCV(cvId, { headerOverride: { avatarUrl: fallbackCustomUrl } });
        }
        if (fallbackCustomUrl) {
          onAvatarChange(fallbackCustomUrl, "custom");
          toast.success("Đã tắt avatar hồ sơ và hiển thị ảnh bạn đã tải lên");
        } else {
          onAvatarChange("", "remove");
          toast.info("Đã tắt avatar hồ sơ. Bạn có thể bấm 'Tải ảnh mới lên' để chọn ảnh riêng.");
        }
        return;
      }

      // Currently OFF -> toggle ON and fetch latest avatar from Thông tin cá nhân
      const res = await profileApi.getMyProfile();
      const profileAvatarUrl = res.data?.avatarUrl?.trim() || "";
      if (!profileAvatarUrl) {
        toast.info("Thông tin cá nhân chưa có ảnh đại diện. Vui lòng cập nhật ở Hồ sơ cá nhân hoặc tải ảnh mới lên.");
        return;
      }
      if (isUsingCustomAvatar && currentAvatarUrl) {
        updateSavedCustomAvatar(currentAvatarUrl);
      }
      if (cvId) {
        await updateCV(cvId, { clearHeaderOverride: true });
      }
      onAvatarChange(profileAvatarUrl, "profile");
      toast.success("Đã bật dùng avatar từ thông tin cá nhân");
    } catch (_catchErr) {
      if (shouldToastInCatch(_catchErr)) {
        toast.error("Không thể chuyển đổi ảnh đại diện");
      }
    } finally {
      setIsSyncingProfileAvatar(false);
    }
  }, [
    cvId,
    currentAvatarUrl,
    isProfileAvatarActive,
    isUsingCustomAvatar,
    onAvatarChange,
    savedCustomAvatarUrl,
    setUploadError,
    updateSavedCustomAvatar,
  ]);

  const handleRemoveAvatar = useCallback(async () => {
    if (!currentAvatarUrl) return;
    try {
      if (cvId) {
        // Clear avatar only on this CV (does not delete personal profile avatar)
        await updateCV(cvId, { headerOverride: { avatarUrl: "" } });
      } else {
        await profileApi.updateMyProfile({ avatarUrl: "" });
      }
      if (isUsingCustomAvatar) {
        updateSavedCustomAvatar("");
      }
      onAvatarChange("", "remove");
      toast.success("Đã xóa ảnh đại diện trên CV (sẽ dùng chữ cái đầu)");
    } catch (_catchErr) {
      if (shouldToastInCatch(_catchErr)) {
        toast.error("Không thể xóa ảnh đại diện");
      }
    }
  }, [cvId, currentAvatarUrl, isUsingCustomAvatar, onAvatarChange, updateSavedCustomAvatar]);

  return (
    <div className="space-y-3">
      {/* Current Avatar Preview */}
      <div className="flex items-center gap-4">
        <div className="relative shrink-0">
          <div className="w-24 h-24 rounded-full border-4 border-[#D6CECC] bg-[#634D4A] overflow-hidden flex items-center justify-center shadow-md">
            {currentAvatarSrc && !uploadError ? (
              <img
                src={currentAvatarSrc}
                alt={fullName || "Avatar"}
                className="w-full h-full object-cover"
                onError={() => setUploadError("Không thể tải ảnh đại diện")}
              />
            ) : (
              <span className="text-2xl font-bold text-white tracking-wider">{initials}</span>
            )}
          </div>
          {currentAvatarUrl && (
            <button
              type="button"
              onClick={handleRemoveAvatar}
              className="absolute -top-1 -right-1 p-1 rounded-full bg-rose-500 text-white hover:bg-rose-600 shadow-lg transition-colors"
              title="Xóa avatar trên CV (dùng chữ cái đầu)"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          )}
        </div>

        <div className="flex-1 min-w-0 space-y-1">
          <p className="text-sm font-medium text-foreground">
            {!currentAvatarUrl
              ? "Chưa có avatar (hiển thị chữ cái đầu)"
              : isUsingCustomAvatar
                ? "Avatar tải riêng cho CV này"
                : "Avatar hiện tại từ thông tin cá nhân"}
          </p>
          <p className="text-xs text-muted">
            Avatar này hiển thị trên CV TopCV (cột trái, tròn 112px)
          </p>
          {uploadError && <p className="text-xs text-rose-500">{uploadError}</p>}
        </div>
      </div>

      {/* Action Buttons */}
      <div className="flex flex-wrap items-center gap-3">
        {/* Toggle use avatar from Thông tin cá nhân */}
        <button
          type="button"
          onClick={handleToggleProfileAvatar}
          disabled={isSyncingProfileAvatar || isUploading}
          aria-pressed={isProfileAvatarActive}
          title={
            isProfileAvatarActive
              ? savedCustomAvatarUrl
                ? "Nhấn lần nữa để tắt và chuyển về ảnh bạn đã tải lên"
                : "Nhấn lần nữa để tắt dùng avatar hồ sơ"
              : "Nhấn để lấy avatar từ Thông tin cá nhân"
          }
          className={cn(
            "inline-flex items-center gap-2 px-3 py-2 rounded-lg border text-sm font-medium transition-colors disabled:opacity-60",
            isProfileAvatarActive
              ? "bg-emerald-50 border-emerald-300 text-emerald-700 hover:bg-emerald-100"
              : "bg-white border-border text-foreground hover:bg-slate-50"
          )}
        >
          {isSyncingProfileAvatar ? (
            <Loader2 className="h-4 w-4 animate-spin" />
          ) : (
            <Check className={cn("h-4 w-4", !isProfileAvatarActive && "opacity-40")} />
          )}
          Dùng avatar hồ sơ
        </button>

        {/* Upload new avatar button */}
        <label
          className={cn(
            "inline-flex items-center gap-2 px-3 py-2 rounded-lg border border-border bg-white text-sm font-medium hover:bg-slate-50 cursor-pointer transition-colors",
            (isUploading || isSyncingProfileAvatar) && "opacity-60 pointer-events-none"
          )}
        >
          {isUploading ? (
            <Loader2 className="h-4 w-4 animate-spin" />
          ) : (
            <Upload className="h-4 w-4" />
          )}
          <span>Tải ảnh mới lên</span>
          <input
            type="file"
            accept=".jpg,.jpeg,.png,.webp,image/jpeg,image/png,image/webp"
            className="hidden"
            onChange={handleUpload}
            disabled={isUploading || isSyncingProfileAvatar}
          />
        </label>
      </div>
    </div>
  );
}
