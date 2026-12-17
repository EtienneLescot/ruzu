import QRCode from "qrcode";

export function normalizePublicUrl(raw: string): string {
  const trimmed = raw.trim().replace(/\/+$/, "");
  if (!trimmed) return "";
  if (/^https?:\/\//i.test(trimmed)) return trimmed;
  return `https://${trimmed}`;
}

export function buildPairUri(publicUrl: string, bootstrapToken: string): string {
  const cleanUrl = normalizePublicUrl(publicUrl);
  const params = new URLSearchParams();
  if (cleanUrl) params.set("u", cleanUrl);
  params.set("t", bootstrapToken.trim());
  return `ruzu://pair?${params.toString()}`;
}

export async function renderQrTerminal(payload: string): Promise<string> {
  return QRCode.toString(payload, {
    type: "terminal",
    small: true,
    errorCorrectionLevel: "M",
  });
}

export async function renderQrSvg(payload: string): Promise<string> {
  return QRCode.toString(payload, {
    type: "svg",
    margin: 2,
    errorCorrectionLevel: "M",
    color: {
      dark: "#07080A",
      light: "#FFFFFF",
    },
  });
}
