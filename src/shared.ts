export const EROFS_COMPRESSORS = ["none", "lz4", "lz4hc", "lzma", "deflate", "zstd"] as const;
export type ErofsCompressor = (typeof EROFS_COMPRESSORS)[number];

export interface HeaderDetection {
  isSparse: boolean;
  fs: "erofs" | "ext4" | "unknown";
}

export function formatBytes(bytes: number): string {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
  if (bytes < 1024 * 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
  return `${(bytes / (1024 * 1024 * 1024)).toFixed(2)} GB`;
}

export async function detectImageHeader(file: File): Promise<HeaderDetection> {
  const slice = file.slice(0, 4096);
  const buf = new Uint8Array(await slice.arrayBuffer());
  const isSparse =
    buf.length >= 4 &&
    buf[0] === 0x3a &&
    buf[1] === 0xff &&
    buf[2] === 0x26 &&
    buf[3] === 0xed;
  if (isSparse) return { isSparse: true, fs: "unknown" };
  if (
    buf.length >= 1028 &&
    buf[1024] === 0xe2 &&
    buf[1025] === 0xe1 &&
    buf[1026] === 0xf5 &&
    buf[1027] === 0xe0
  ) {
    return { isSparse: false, fs: "erofs" };
  }
  if (buf.length >= 1082 && buf[1080] === 0x53 && buf[1081] === 0xef) {
    return { isSparse: false, fs: "ext4" };
  }
  return { isSparse: false, fs: "unknown" };
}

export function suggestOutputName(inputName: string, suffix: string): string {
  const dotIdx = inputName.lastIndexOf(".");
  if (dotIdx <= 0) return `${inputName}_${suffix}.img`;
  return `${inputName.slice(0, dotIdx)}_${suffix}${inputName.slice(dotIdx)}`;
}
