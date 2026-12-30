import { render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { clearAuthSession, setAccessToken, setCurrentUserId } from "../../../api/client";
import { profileApi } from "../../../api/endpoints/profile.api";
import { clearSignedFileUrlCache } from "../../../hooks/useSignedFileUrl";
import { CVAvatarEditor } from "../CVAvatarEditor";
import { TopCVTemplate } from "../TopCVTemplate";

describe("CV avatar signed URL loading", () => {
  beforeEach(() => {
    clearSignedFileUrlCache();
    clearAuthSession();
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
});
