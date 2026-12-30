import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { clearAuthSession, setAccessToken, setCurrentUserId } from "../../../api/client";
import * as profileApiModule from "../../../api/endpoints/profile.api";
import { profileApi } from "../../../api/endpoints/profile.api";
import { clearSignedFileUrlCache } from "../../../hooks/useSignedFileUrl";
import { CVAvatarEditor } from "../CVAvatarEditor";
import { TopCVTemplate } from "../TopCVTemplate";

describe("CV avatar signed URL loading", () => {
  beforeEach(() => {
    clearSignedFileUrlCache();
    clearAuthSession();
    localStorage.clear();
    vi.restoreAllMocks();
  });

  it("renders signed avatar URLs in CVAvatarEditor and TopCVTemplate without unsigned <img> fetch", async () => {
    setAccessToken("jwt-token");
    setCurrentUserId("cand-1");
    const rawAvatarPath = "/api/v1/files/minio/8db775c8-63ea-46b8-a945-fff4ed86868f.png";
    const signedAvatarPath = `${rawAvatarPath}?exp=9999999999&sig=valid-sig`;

    const signSpy = vi.spyOn(profileApi, "signFileUrl").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: { url: signedAvatarPath },
      timestamp: "",
    });

    render(
      <>
        <CVAvatarEditor
          cvId="cv-1"
          currentAvatarUrl={rawAvatarPath}
          isUsingCustomAvatar={true}
          fullName="Trần Thị Bình"
          onAvatarChange={vi.fn()}
        />
        <TopCVTemplate
          title="CV Frontend"
          header={{ fullName: "Trần Thị Bình", avatarUrl: rawAvatarPath }}
          sections={[]}
        />
      </>
    );

    await waitFor(() => {
      const imgs = screen.getAllByAltText("Trần Thị Bình");
      expect(imgs).toHaveLength(2);
      imgs.forEach((img) => {
        expect(img.getAttribute("src")).toContain("?exp=9999999999&sig=valid-sig");
      });
    });

    // Deduplicated across CVAvatarEditor and TopCVTemplate for the same URL
    expect(signSpy).toHaveBeenCalledTimes(1);
    expect(signSpy).toHaveBeenCalledWith(rawAvatarPath);
  });

  it("uploads one-time CV avatar without touching personal profile or caching in localStorage", async () => {
    const uploadedPath = "/api/v1/files/minio/custom-cv-only.png";
    const uploadSpy = vi.spyOn(profileApi, "uploadFile").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: {
        url: uploadedPath,
        signedUrl: `${uploadedPath}?exp=9999999999&sig=cv-sig`,
      },
      timestamp: "",
    } as never);
    const updateCvSpy = vi.spyOn(profileApiModule, "updateCV").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: {} as never,
      timestamp: "",
    });
    const updateProfileSpy = vi.spyOn(profileApi, "updateMyProfile");
    const onAvatarChange = vi.fn();

    const { container } = render(
      <CVAvatarEditor
        cvId="cv-only-1"
        currentAvatarUrl="/api/v1/files/minio/profile-avatar.png"
        isUsingCustomAvatar={false}
        fullName="Trần Thị Bình"
        onAvatarChange={onAvatarChange}
      />
    );

    const fileInput = container.querySelector('input[type="file"]') as HTMLInputElement;
    expect(fileInput).not.toBeNull();
    const file = new File(["png-bytes"], "one-off.png", { type: "image/png" });
    fireEvent.change(fileInput, { target: { files: [file] } });

    await waitFor(() => {
      expect(uploadSpy).toHaveBeenCalledTimes(1);
      expect(updateCvSpy).toHaveBeenCalledWith("cv-only-1", {
        headerOverride: { avatarUrl: uploadedPath },
      });
      expect(onAvatarChange).toHaveBeenCalledWith(uploadedPath, "custom");
    });

    expect(updateProfileSpy).not.toHaveBeenCalled();
    expect(localStorage.getItem("rikkei_cv_custom_avatar_cv-only-1")).toBeNull();
  });

  it("toggling off profile avatar clears CV avatar without restoring any cached one-time upload", async () => {
    localStorage.setItem("rikkei_cv_custom_avatar_cv-1", "/api/v1/files/minio/stale-cached.png");
    const updateCvSpy = vi.spyOn(profileApiModule, "updateCV").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: {} as never,
      timestamp: "",
    });
    const onAvatarChange = vi.fn();

    render(
      <CVAvatarEditor
        cvId="cv-1"
        currentAvatarUrl="/api/v1/files/minio/profile-avatar.png"
        isUsingCustomAvatar={false}
        fullName="Trần Thị Bình"
        onAvatarChange={onAvatarChange}
      />
    );

    fireEvent.click(screen.getByRole("button", { name: /Dùng avatar hồ sơ/i }));

    await waitFor(() => {
      expect(updateCvSpy).toHaveBeenCalledWith("cv-1", {
        headerOverride: { avatarUrl: "" },
      });
      expect(onAvatarChange).toHaveBeenCalledWith("", "remove");
    });
  });

  it("removing CV avatar clears only the CV header override without modifying personal profile", async () => {
    const updateCvSpy = vi.spyOn(profileApiModule, "updateCV").mockResolvedValue({
      success: true,
      statusCode: 200,
      message: "OK",
      data: {} as never,
      timestamp: "",
    });
    const updateProfileSpy = vi.spyOn(profileApi, "updateMyProfile");
    const onAvatarChange = vi.fn();

    render(
      <CVAvatarEditor
        cvId="cv-remove-1"
        currentAvatarUrl="/api/v1/files/minio/custom-cv.png"
        isUsingCustomAvatar={true}
        fullName="Trần Thị Bình"
        onAvatarChange={onAvatarChange}
      />
    );

    fireEvent.click(screen.getByTitle(/Xóa avatar trên CV/i));

    await waitFor(() => {
      expect(updateCvSpy).toHaveBeenCalledWith("cv-remove-1", {
        headerOverride: { avatarUrl: "" },
      });
      expect(onAvatarChange).toHaveBeenCalledWith("", "remove");
    });
    expect(updateProfileSpy).not.toHaveBeenCalled();
  });
});
