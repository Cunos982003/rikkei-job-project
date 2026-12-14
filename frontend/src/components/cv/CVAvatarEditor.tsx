import { useState, useCallback } from "react";
import { Upload, X, Check } from "lucide-react";
import { cn } from "../../utils/cn";
import { resolveAssetUrl } from "../../api/client";
import { profileApi } from "../../api/endpoints/profile.api";
import { toast } from "sonner";

const MAX_UPLOAD_BYTES = 5 * 1024 * 1024;

function getInitials(name?: string): string {
  if (!name?.trim()) return "CV";
  const parts = name.trim().split(/\s+/);
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}

interface CVAvatarEditorProps {
  /** Current avatar URL from profile */
  currentAvatarUrl?: string;
  /** User's full name for initials fallback */
  fullName?: string;
  /** Callback when avatar changes - should update profile and refresh preview */
  onAvatarChange: (newAvatarUrl: string) => void;
}

export function CVAvatarEditor({
  currentAvatarUrl,
  fullName,
  onAvatarChange,
}: CVAvatarEditorProps) {
  const [uploadError, setUploadError] = useState<string | null>(null);

  const currentAvatarSrc = currentAvatarUrl ? resolveAssetUrl(currentAvatarUrl) : "";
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
          const blob = await new Promise<Blob | null>(resolve => canvas.toBlob(resolve, "image/png"));
          if (blob) {
            uploadTarget = new File([blob], "avatar.png", { type: "image/png" });
          }
        }
        bitmap.close();
      } catch {
        // Fallback to original file
      }

      const res = await profileApi.uploadFile(uploadTarget);
      const uploadedUrl = res.data?.url;
      if (uploadedUrl) {
        // Save the avatar URL to the profile
        await profileApi.updateMyProfile({ avatarUrl: uploadedUrl });
        onAvatarChange(uploadedUrl);
        toast.success("Đã cập nhật ảnh đại diện");
              }
    } catch (err: any) {
      const msg = err?.response?.data?.message || "Không thể tải ảnh lên (chỉ hỗ trợ JPG, PNG, WebP).";
      setUploadError(msg);
      toast.error(msg);
    }
  }, [onAvatarChange]);

  const handleUseCurrent = useCallback(() => {
    if (currentAvatarUrl) {
      onAvatarChange(currentAvatarUrl);
      toast.success("Đang dùng avatar từ hồ sơ");
    }
      }, [currentAvatarUrl, onAvatarChange]);

  const handleRemoveAvatar = useCallback(async () => {
    if (!currentAvatarUrl) return;
    try {
      // Clear the avatar URL in the profile
      await profileApi.updateMyProfile({ avatarUrl: "" });
      onAvatarChange("");
      toast.success("Đã xóa ảnh đại diện (sẽ dùng chữ cái đầu)");
    } catch (err) {
      toast.error("Không thể xóa ảnh đại diện");
    }
      }, [currentAvatarUrl, onAvatarChange]);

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
                onError={() => setUploadError("Failed to load")}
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
              title="Xóa avatar (dùng chữ cái đầu)"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          )}
        </div>

        <div className="flex-1 min-w-0 space-y-1">
          <p className="text-sm font-medium text-foreground">
            {currentAvatarUrl ? "Avatar hiện tại từ hồ sơ" : "Chưa có avatar (hiển thị chữ cái đầu)"}
          </p>
          <p className="text-xs text-muted">
            Avatar này hiển thị trên CV TopCV (cột trái, tròn 112px)
          </p>
          {uploadError && <p className="text-xs text-rose-500">{uploadError}</p>}
        </div>
      </div>

      {/* Action Buttons */}
      <div className="flex flex-wrap items-center gap-3">
        {/* Use current avatar button */}
        {currentAvatarUrl && (
          <button
            type="button"
            onClick={handleUseCurrent}
                        className={cn(
              "inline-flex items-center gap-2 px-3 py-2 rounded-lg border text-sm font-medium transition-colors",
              "bg-emerald-50 border-emerald-200 text-emerald-700 hover:bg-emerald-100"
            )}
          >
            <Check className="h-4 w-4" />
            Dùng avatar hồ sơ
          </button>
        )}

        {/* Upload new avatar button */}
        <label className="inline-flex items-center gap-2 px-3 py-2 rounded-lg border border-border bg-white text-sm font-medium hover:bg-slate-50 cursor-pointer transition-colors">
          <Upload className="h-4 w-4" />
          <span>Tải ảnh mới lên</span>
          <input
            type="file"
            accept=".jpg,.jpeg,.png,.webp,image/jpeg,image/png,image/webp"
            className="hidden"
            onChange={handleUpload}
                      />
        </label>

              </div>
    </div>
  );
}