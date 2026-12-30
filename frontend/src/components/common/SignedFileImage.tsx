import React from "react";
import { useSignedFileUrl } from "../../hooks/useSignedFileUrl";

interface SignedFileImageProps extends Omit<React.ImgHTMLAttributes<HTMLImageElement>, "src"> {
  rawSrc?: string | null;
  fallback?: React.ReactNode;
}

export function SignedFileImage({
  rawSrc,
  fallback = null,
  ...imgProps
}: SignedFileImageProps) {
  const signedSrc = useSignedFileUrl(rawSrc);
  if (!signedSrc) {
    return <>{fallback}</>;
  }
  return <img src={signedSrc} {...imgProps} />;
}
