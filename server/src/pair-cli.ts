import { normalizePublicUrl } from "./pairing.js";

async function main(): Promise<void> {
  const port = Number(process.env.AGY_HUB_PORT || 8787);
  const argUrl = process.argv[2] ? normalizePublicUrl(process.argv[2]) : "";
  const publicUrl = argUrl || normalizePublicUrl(process.env.RUZU_PUBLIC_URL || "");

  const res = await fetch(`http://127.0.0.1:${port}/internal/pair/bootstrap`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ publicUrl }),
  });

  if (!res.ok) {
    const text = await res.text();
    console.error(`[ruzu-pair] Échec (${res.status}): ${text}`);
    process.exit(1);
  }

  const data = (await res.json()) as {
    ok: boolean;
    token: string;
    expiresAt: number;
    publicUrl: string;
    pairUri: string;
    qrTerminal: string;
  };

  const mins = Math.max(1, Math.round((data.expiresAt - Date.now()) / 60_000));
  console.log("");
  console.log("  Ruzu · Appairage mobile (usage unique, expire dans " + mins + " min)");
  console.log("  ─────────────────────────────────────────────────────────────");
  console.log("");
  console.log(data.qrTerminal);
  console.log("  Lien d'appairage : " + data.pairUri);
  if (data.publicUrl) {
    console.log("  URL de la VM     : " + data.publicUrl);
  }
  console.log("");
  console.log("  Ouvre l'app Ruzu sur ton téléphone -> « Scanner le QR code ».");
  console.log("");
}

main().catch((err) => {
  console.error("[ruzu-pair] Erreur:", err instanceof Error ? err.message : err);
  process.exit(1);
});
