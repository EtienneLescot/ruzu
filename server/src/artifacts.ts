import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import type { ArtifactRecord, HubDatabase, StoredArtifactRow } from "./db.js";

const MAX_ARTIFACT_BYTES = 50 * 1024 * 1024; // 50 MiB

const MIME_BY_EXT: Record<string, string> = {
  ".md": "text/markdown; charset=utf-8",
  ".markdown": "text/markdown; charset=utf-8",
  ".txt": "text/plain; charset=utf-8",
  ".log": "text/plain; charset=utf-8",
  ".csv": "text/csv; charset=utf-8",
  ".tsv": "text/tab-separated-values; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".xml": "application/xml; charset=utf-8",
  ".yaml": "application/yaml; charset=utf-8",
  ".yml": "application/yaml; charset=utf-8",
  ".html": "text/html; charset=utf-8",
  ".htm": "text/html; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".ts": "text/typescript; charset=utf-8",
  ".py": "text/x-python; charset=utf-8",
  ".pdf": "application/pdf",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
  ".webp": "image/webp",
  ".gif": "image/gif",
  ".svg": "image/svg+xml",
  ".zip": "application/zip",
  ".gz": "application/gzip",
  ".tar": "application/x-tar",
  ".docx": "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
  ".xlsx": "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
  ".pptx": "application/vnd.openxmlformats-officedocument.presentationml.presentation",
  ".mp3": "audio/mpeg",
  ".wav": "audio/wav",
  ".mp4": "video/mp4",
};

export function detectMimeType(filename: string): string {
  const ext = path.extname(filename).toLowerCase();
  return MIME_BY_EXT[ext] || "application/octet-stream";
}

export function buildSafeContentDisposition(filename: string): string {
  const base = path.basename(filename || "file").replace(/[\r\n\0/\\]/g, "_").trim() || "file";
  const asciiFallback = base.replace(/[^a-zA-Z0-9._-]/g, "_").replace(/^_+$/, "file").slice(0, 140) || "file";
  const encoded = encodeURIComponent(base).replace(/['()*]/g, (c) =>
    `%${c.charCodeAt(0).toString(16).toUpperCase()}`
  );
  return `attachment; filename="${asciiFallback}"; filename*=UTF-8''${encoded}`;
}

export interface ResolvedWorkspaceFile {
  absPath: string;
  relPath: string;
  filename: string;
  sizeBytes: number;
}

export class ArtifactManager {
  constructor(
    private readonly db: HubDatabase,
    private readonly workspaceDir: string,
    private readonly onChanged?: (threadId: string) => void
  ) {}

  /**
   * Resolves a file path strictly inside `workspaceDir`, rejecting path traversal (`..`),
   * null bytes, non-regular files, and symlinks pointing outside `workspaceDir`.
   */
  resolveSafeWorkspacePath(rawFilePath: string): ResolvedWorkspaceFile {
    const trimmed = (rawFilePath || "").trim();
    if (!trimmed) {
      throw new Error("Chemin de fichier requis.");
    }
    if (trimmed.includes("\0")) {
      throw new Error("Chemin de fichier invalide.");
    }

    // Reject explicit parent traversal segments early (works for both POSIX and Windows separators)
    const normalizedSegments = trimmed.replace(/\\/g, "/").split("/");
    if (normalizedSegments.includes("..")) {
      throw new Error("Chemin interdit : la traversée de répertoire ('..') est bloquée.");
    }

    fs.mkdirSync(this.workspaceDir, { recursive: true });
    const realRoot = fs.realpathSync(this.workspaceDir);

    const candidate = path.isAbsolute(trimmed)
      ? path.resolve(trimmed)
      : path.resolve(realRoot, trimmed);

    const relPreliminary = path.relative(realRoot, candidate);
    if (!relPreliminary || relPreliminary.startsWith("..") || path.isAbsolute(relPreliminary)) {
      throw new Error("Chemin interdit : le fichier doit se trouver dans l'espace de travail.");
    }

    if (!fs.existsSync(candidate)) {
      throw new Error(`Fichier introuvable dans l'espace de travail : ${trimmed}`);
    }

    const realTarget = fs.realpathSync(candidate);
    const relReal = path.relative(realRoot, realTarget);
    if (!relReal || relReal.startsWith("..") || path.isAbsolute(relReal)) {
      throw new Error("Lien symbolique interdit : la cible sort de l'espace de travail.");
    }

    const stat = fs.statSync(realTarget);
    if (!stat.isFile()) {
      throw new Error("Seuls les fichiers réguliers peuvent être publiés.");
    }
    if (stat.size > MAX_ARTIFACT_BYTES) {
      throw new Error("Fichier trop volumineux (limite : 50 Mo).");
    }

    return {
      absPath: realTarget,
      relPath: relReal.replace(/\\/g, "/"),
      filename: path.basename(realTarget),
      sizeBytes: stat.size,
    };
  }

  publish(input: { filePath: string; title?: string; threadId?: string }): ArtifactRecord {
    const resolved = this.resolveSafeWorkspacePath(input.filePath);
    const threadId = (input.threadId || "main").trim() || "main";
    const title = (input.title || "").trim().slice(0, 140) || resolved.filename;
    const mimeType = detectMimeType(resolved.filename);
    const id = `art_${crypto.randomBytes(8).toString("hex")}`;

    const record = this.db.addArtifact({
      id,
      threadId,
      title,
      filename: resolved.filename,
      mimeType,
      sizeBytes: resolved.sizeBytes,
      relPath: resolved.relPath,
    });
    this.onChanged?.(threadId);
    return record;
  }

  publishBuffer(input: {
    bytes: Buffer;
    filename: string;
    title?: string;
    threadId?: string;
  }): ArtifactRecord {
    if (!input.bytes || input.bytes.length === 0) {
      throw new Error("Contenu média vide.");
    }
    if (input.bytes.length > MAX_ARTIFACT_BYTES) {
      throw new Error("Fichier trop volumineux (limite : 50 Mo).");
    }
    const safeBase = path
      .basename(input.filename || "media.png")
      .replace(/[^a-zA-Z0-9._-]/g, "_")
      .slice(0, 96) || "media.png";
    const mediaDir = path.join(this.workspaceDir, ".ruzu-media");
    fs.mkdirSync(mediaDir, { recursive: true });
    const uniqueName = `${Date.now()}-${crypto.randomBytes(4).toString("hex")}-${safeBase}`;
    const relPath = `.ruzu-media/${uniqueName}`;
    fs.writeFileSync(path.join(mediaDir, uniqueName), input.bytes);
    return this.publish({
      filePath: relPath,
      title: input.title || safeBase,
      threadId: input.threadId,
    });
  }

  resolveDownload(id: string): {
    artifact: StoredArtifactRow;
    absPath: string;
    sizeBytes: number;
    contentDisposition: string;
  } | null {
    const row = this.db.getArtifactInternal(id);
    if (!row) return null;
    // Re-verify containment at download time (defense-in-depth against post-publish symlink swaps)
    const resolved = this.resolveSafeWorkspacePath(row.relPath);
    return {
      artifact: row,
      absPath: resolved.absPath,
      sizeBytes: resolved.sizeBytes,
      contentDisposition: buildSafeContentDisposition(row.filename),
    };
  }
}
