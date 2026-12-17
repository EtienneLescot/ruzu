import { ImapFlow } from "imapflow";
import nodemailer from "nodemailer";

export interface EmailImapSecrets {
  email: string;
  password: string;
  imapHost: string;
  imapPort: number;
  imapSecure: boolean;
  smtpHost: string;
  smtpPort: number;
  smtpSecure: boolean;
  displayName?: string;
}

export interface EmailProviderPreset {
  id: string;
  label: string;
  imapHost: string;
  imapPort: number;
  imapSecure: boolean;
  smtpHost: string;
  smtpPort: number;
  smtpSecure: boolean;
}

export const EMAIL_PRESETS: Record<string, EmailProviderPreset> = {
  gmail: {
    id: "gmail",
    label: "Gmail (Mot de passe d'application)",
    imapHost: "imap.gmail.com",
    imapPort: 993,
    imapSecure: true,
    smtpHost: "smtp.gmail.com",
    smtpPort: 465,
    smtpSecure: true,
  },
  icloud: {
    id: "icloud",
    label: "iCloud Mail",
    imapHost: "imap.mail.me.com",
    imapPort: 993,
    imapSecure: true,
    smtpHost: "smtp.mail.me.com",
    smtpPort: 587,
    smtpSecure: false,
  },
  outlook: {
    id: "outlook",
    label: "Outlook / Office 365",
    imapHost: "outlook.office365.com",
    imapPort: 993,
    imapSecure: true,
    smtpHost: "smtp.office365.com",
    smtpPort: 587,
    smtpSecure: false,
  },
  ovh: {
    id: "ovh",
    label: "OVHcloud Mail",
    imapHost: "ssl0.ovh.net",
    imapPort: 993,
    imapSecure: true,
    smtpHost: "ssl0.ovh.net",
    smtpPort: 465,
    smtpSecure: true,
  },
  fastmail: {
    id: "fastmail",
    label: "Fastmail",
    imapHost: "imap.fastmail.com",
    imapPort: 993,
    imapSecure: true,
    smtpHost: "smtp.fastmail.com",
    smtpPort: 465,
    smtpSecure: true,
  },
};

function createImapClient(cfg: EmailImapSecrets): ImapFlow {
  return new ImapFlow({
    host: cfg.imapHost,
    port: cfg.imapPort,
    secure: cfg.imapSecure,
    auth: { user: cfg.email, pass: cfg.password },
    logger: false,
    connectionTimeout: 12_000,
  });
}

function createSmtpTransport(cfg: EmailImapSecrets) {
  return nodemailer.createTransport({
    host: cfg.smtpHost,
    port: cfg.smtpPort,
    secure: cfg.smtpSecure,
    auth: { user: cfg.email, pass: cfg.password },
    connectionTimeout: 12_000,
  });
}

export async function verifyEmailConnection(cfg: EmailImapSecrets): Promise<void> {
  const imap = createImapClient(cfg);
  await imap.connect();
  await imap.logout();
  const smtp = createSmtpTransport(cfg);
  await smtp.verify();
}

export async function emailSearch(
  cfg: EmailImapSecrets,
  input: { query?: string; mailbox?: string; maxResults?: number }
) {
  const limit = Math.min(Math.max(input.maxResults || 10, 1), 25);
  const mailbox = input.mailbox?.trim() || "INBOX";
  const client = createImapClient(cfg);
  await client.connect();
  try {
    const lock = await client.getMailboxLock(mailbox);
    try {
      const searchCriteria = input.query?.trim() ? { text: input.query.trim() } : { all: true };
      const uidsRaw = await client.search(searchCriteria, { uid: true });
      const uids = Array.isArray(uidsRaw) ? uidsRaw.slice(-limit).reverse() : [];
      const items: Array<{ uid: number; from: string; subject: string; date: string; seen: boolean }> = [];
      for (const uid of uids) {
        const msg = await client.fetchOne(uid, { envelope: true, flags: true }, { uid: true });
        if (!msg) continue;
        const fromAddr = msg.envelope?.from?.[0];
        const from = fromAddr ? `${fromAddr.name ? `${fromAddr.name} ` : ""}<${fromAddr.address || ""}>`.trim() : "";
        items.push({
          uid,
          from,
          subject: msg.envelope?.subject || "(Sans objet)",
          date: msg.envelope?.date instanceof Date ? msg.envelope.date.toISOString() : String(msg.envelope?.date || ""),
          seen: Boolean(msg.flags?.has("\\Seen")),
        });
      }
      return { mailbox, count: items.length, messages: items };
    } finally {
      lock.release();
    }
  } finally {
    await client.logout().catch(() => {});
  }
}

export async function emailRead(cfg: EmailImapSecrets, input: { uid: number; mailbox?: string }) {
  const mailbox = input.mailbox?.trim() || "INBOX";
  const client = createImapClient(cfg);
  await client.connect();
  try {
    const lock = await client.getMailboxLock(mailbox);
    try {
      const msg = await client.fetchOne(input.uid, { envelope: true, source: true }, { uid: true });
      if (!msg) throw new Error(`Message UID ${input.uid} introuvable dans ${mailbox}.`);
      const raw = msg.source ? msg.source.toString("utf8") : "";
      const splitIdx = raw.indexOf("\r\n\r\n");
      const bodyPart = splitIdx >= 0 ? raw.slice(splitIdx + 4) : raw;
      const cleanBody = bodyPart
        .replace(/<[^>]+>/g, " ")
        .replace(/\s+/g, " ")
        .trim()
        .slice(0, 12_000);
      const fromAddr = msg.envelope?.from?.[0];
      return {
        uid: input.uid,
        from: fromAddr?.address || "",
        subject: msg.envelope?.subject || "(Sans objet)",
        date: msg.envelope?.date instanceof Date ? msg.envelope.date.toISOString() : String(msg.envelope?.date || ""),
        body: cleanBody,
      };
    } finally {
      lock.release();
    }
  } finally {
    await client.logout().catch(() => {});
  }
}

export async function emailSaveDraft(
  cfg: EmailImapSecrets,
  input: { to: string; subject: string; body: string; cc?: string }
) {
  const client = createImapClient(cfg);
  await client.connect();
  try {
    const mailboxes = await client.list();
    const draftBox =
      mailboxes.find((m) => m.specialUse === "\\Drafts")?.path ||
      mailboxes.find((m) => /draft|brouillon/i.test(m.path))?.path ||
      "Drafts";
    const rawMime = [
      `From: ${cfg.email}`,
      `To: ${input.to.replace(/[\r\n]/g, "")}`,
      ...(input.cc ? [`Cc: ${input.cc.replace(/[\r\n]/g, "")}`] : []),
      `Subject: ${input.subject.replace(/[\r\n]/g, " ")}`,
      'Content-Type: text/plain; charset="UTF-8"',
      "",
      input.body,
    ].join("\r\n");
    await client.append(draftBox, Buffer.from(rawMime, "utf8"), ["\\Draft", "\\Seen"]);
    return { ok: true, mailbox: draftBox, to: input.to, subject: input.subject };
  } finally {
    await client.logout().catch(() => {});
  }
}

export async function emailSend(
  cfg: EmailImapSecrets,
  input: { to: string; subject: string; body: string; cc?: string }
) {
  const transport = createSmtpTransport(cfg);
  const info = await transport.sendMail({
    from: cfg.displayName ? `"${cfg.displayName}" <${cfg.email}>` : cfg.email,
    to: input.to,
    cc: input.cc,
    subject: input.subject,
    text: input.body,
  });
  return { ok: true, messageId: info.messageId, to: input.to, subject: input.subject };
}
