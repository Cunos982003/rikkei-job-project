interface SaveFilePickerAcceptType {
  description?: string;
  accept: Record<string, string[]>;
}

interface SaveFilePickerOptions {
  suggestedName?: string;
  types?: SaveFilePickerAcceptType[];
}

interface FileSystemWritableFileStreamLike {
  write: (data: Blob) => Promise<void>;
  close: () => Promise<void>;
}

interface FileSystemFileHandleLike {
  createWritable: () => Promise<FileSystemWritableFileStreamLike>;
}

type ShowSaveFilePickerFn = (
  options?: SaveFilePickerOptions
) => Promise<FileSystemFileHandleLike>;

/**
 * Prompts the user to pick a save location via File System Access API when available,
 * falling back to standard browser download. Returns false if the user cancelled.
 */
export async function saveBlobWithFilePicker(
  blob: Blob,
  suggestedName: string
): Promise<boolean> {
  const picker = (window as unknown as { showSaveFilePicker?: ShowSaveFilePickerFn })
    .showSaveFilePicker;

  if (typeof picker === "function") {
    const isWebm = suggestedName.toLowerCase().endsWith(".webm");
    try {
      const handle = await picker({
        suggestedName,
        types: [
          isWebm
            ? { description: "Video WebM", accept: { "video/webm": [".webm"] } }
            : { description: "Video MP4", accept: { "video/mp4": [".mp4"] } },
        ],
      });
      const writable = await handle.createWritable();
      await writable.write(blob);
      await writable.close();
      return true;
    } catch (err) {
      if (err instanceof DOMException && err.name === "AbortError") {
        return false;
      }
      // Fall through to anchor download if picker fails for non-cancel reasons
    }
  }

  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = suggestedName;
  document.body.appendChild(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
  return true;
}
