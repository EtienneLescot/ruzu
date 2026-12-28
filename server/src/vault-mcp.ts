import readline from "node:readline";

const HUB_BASE = `http://127.0.0.1:${process.env.AGY_HUB_PORT || "8787"}`;

interface RpcRequest {
  jsonrpc?: string;
  id?: string | number | null;
  method?: string;
  params?: Record<string, unknown>;
}

const TOOLS = [
  {
    name: "ask_user_choice",
    description:
      "Affiche une modale native interactive sur le téléphone de l'utilisateur pour lui faire choisir une option en 1 tap. Supporte une hiérarchie claire : options principales visibles immédiatement + options secondaires (secondary: true) repliées sous un accordéon (ex. 'Autres moyens de se connecter'). Outil 100 % agnostique : utilise-le TOUJOURS dès qu'il y a plusieurs options à choisir, avec un langage naturel sans jargon.",
    inputSchema: {
      type: "object",
      properties: {
        title: {
          type: "string",
          description: "Titre court et clair de la modale (ex: 'Connexion à ElevenLabs').",
        },
        message: {
          type: "string",
          description: "Question courte en langage naturel (ex: 'Comment souhaites-tu te connecter ?').",
        },
        options: {
          type: "array",
          minItems: 2,
          maxItems: 8,
          items: {
            type: "object",
            properties: {
              id: { type: "string", description: "Identifiant court de l'option (ex: 'gpm', 'google_sso', 'mobile_credentials')." },
              label: { type: "string", description: "Libellé court affiché sur le bouton (ex: 'Continuer avec Google Password Manager')." },
              description: { type: "string", description: "Courte précision optionnelle (ex: 'Remplissage automatique sécurisé')." },
              secondary: { type: "boolean", description: "Met cette option dans le bloc repliable secondaire (false par défaut)." },
            },
            required: ["id", "label"],
            additionalProperties: false,
          },
        },
        secondaryLabel: {
          type: "string",
          description: "Titre du bloc repliable pour les options secondary=true (ex: 'Autres moyens de se connecter').",
        },
        allowCancel: {
          type: "boolean",
          description: "Afficher un bouton Annuler (true par défaut).",
        },
      },
      required: ["title", "options"],
      additionalProperties: false,
    },
  },
  {
    name: "vault_request_credentials",
    description:
      "Remplit les identifiants sur la page de connexion active sans exposer aucun secret au modèle. Si tryGpmFirst=true (par défaut) et que Google Password Manager est activé et autorisé, essaie d'abord l'autofill Google Password Manager de Chrome (y compris en 2 étapes : identifiant étape 1 + mot de passe étape 2). Si gpmOnly=true, renvoie un échec rapide sans ouvrir la modale téléphone bloquante pour te laisser ajuster la navigation avant de déranger l'utilisateur. Si tryGpmFirst=false, ouvre directement la modale sécurisée du téléphone.",
    inputSchema: {
      type: "object",
      properties: {
        domain: {
          type: "string",
          description: "Domaine exact de la page de connexion ouverte dans Chrome (ex: elevenlabs.io, amazon.fr, github.com).",
        },
        reason: {
          type: "string",
          description: "Courte explication en français affichée sur le téléphone de l'utilisateur.",
        },
        submit: {
          type: "boolean",
          description: "Soumettre automatiquement le formulaire après injection (true par défaut).",
        },
        tryGpmFirst: {
          type: "boolean",
          description: "Essayer Google Password Manager dans Chrome en priorité avant la modale téléphone (true par défaut ; false si l'utilisateur a choisi de saisir ses identifiants sur son téléphone).",
        },
        gpmOnly: {
          type: "boolean",
          description: "Si true, essaie uniquement Google Password Manager dans Chrome sans basculer automatiquement sur la modale téléphone en cas d'échec (retour immédiat avec gpmHasEntry et savedUsernames).",
        },
        preferredUsername: {
          type: "string",
          description: "Identifiant/email non-secret optionnel à utiliser pour l'étape 1 d'un login en 2 étapes lorsque plusieurs fiches existent dans Google Password Manager.",
        },
      },
      required: ["domain"],
      additionalProperties: false,
    },
  },
  {
    name: "vault_inject_password",
    description:
      "Injecte à l'aveugle le mot de passe mis en attente (credentialToken retourné par vault_request_credentials) dès que tu as fait apparaître le champ mot de passe (après avoir cliqué Suivant, fermé une bannière ou sélectionné 'Essayer une autre méthode -> Mot de passe'). Le jeton est à usage unique et effacé immédiatement de la RAM. Zéro interruption pour l'utilisateur.",
    inputSchema: {
      type: "object",
      properties: {
        domain: {
          type: "string",
          description: "Domaine de la page de connexion active.",
        },
        credentialToken: {
          type: "string",
          description: "Jeton opaque retourné par vault_request_credentials lorsque passwordPending=true.",
        },
        submit: {
          type: "boolean",
          description: "Soumettre automatiquement après injection (true par défaut).",
        },
      },
      required: ["domain", "credentialToken"],
      additionalProperties: false,
    },
  },
  {
    name: "vault_request_otp",
    description:
      "Ouvre directement la modale native de saisie de code 2FA sur le téléphone de l'utilisateur avec le message exact que tu as lu à l'écran (ex: 'Code à 6 chiffres envoyé par SMS au ••••84' ou 'Code Google Authenticator'), puis injecte ce code à l'aveugle dans le ou les champs OTP de la page Chrome (sans jamais exposer le code au LLM).",
    inputSchema: {
      type: "object",
      properties: {
        domain: {
          type: "string",
          description: "Domaine de la page 2FA active.",
        },
        prompt: {
          type: "string",
          description: "Consigne claire en français reprise de ce que tu vois à l'écran pour guider l'utilisateur.",
        },
        digits: {
          type: "number",
          description: "Nombre de chiffres attendus (ex: 6 par défaut).",
        },
        submit: {
          type: "boolean",
          description: "Soumettre automatiquement après saisie (true par défaut).",
        },
      },
      required: ["domain", "prompt"],
      additionalProperties: false,
    },
  },
  {
    name: "vault_request_push_approval",
    description:
      "Affiche sur le téléphone de l'utilisateur une carte d'attente native pour une validation 2FA par notification push / application mobile (avec le code de correspondance éventuel lu à l'écran, ex: '42'), et attend que l'utilisateur confirme ou que la page avance.",
    inputSchema: {
      type: "object",
      properties: {
        domain: {
          type: "string",
          description: "Domaine de la page de vérification active.",
        },
        prompt: {
          type: "string",
          description: "Consigne claire en français décrivant la validation attendue (ex: 'Valide la notification sur ton appli bancaire').",
        },
        matchCode: {
          type: "string",
          description: "Code ou nombre à sélectionner dans la notification si la page en affiche un (ex: '42').",
        },
      },
      required: ["domain", "prompt"],
      additionalProperties: false,
    },
  },
  {
    name: "vault_mark_connected",
    description:
      "Enregistre le site dans la liste des sites connectés de l'utilisateur UNIQUEMENT après avoir vérifié visuellement (browser_snapshot / screenshot) que la session est bien connectée.",
    inputSchema: {
      type: "object",
      properties: {
        domain: {
          type: "string",
          description: "Domaine du site maintenant connecté (ex: github.com, amazon.fr).",
        },
        url: {
          type: "string",
          description: "URL courante de la page connectée (optionnel).",
        },
      },
      required: ["domain"],
      additionalProperties: false,
    },
  },
  {
    name: "gpm_status",
    description:
      "Vérifie les sites déjà connectés, l'état de Google Password Manager dans Chrome VM, et (si domain est fourni) si une fiche existe déjà pour ce domaine avec son identifiant/email non secret (sans jamais exposer aucun mot de passe).",
    inputSchema: {
      type: "object",
      properties: {
        domain: {
          type: "string",
          description: "Domaine optionnel à vérifier dans les métadonnées non-secrètes de Google Password Manager (ex: amazon.fr).",
        },
      },
      additionalProperties: false,
    },
  },
  {
    name: "gpm_lookup_domain",
    description:
      "Vérifie avant toute tentative si Google Password Manager contient une fiche enregistrée pour un domaine donné et retourne uniquement les métadonnées non-secrètes (hasEntry, count, usernames/emails enregistrés — jamais de mot de passe). Utile pour les connexions en 2 étapes.",
    inputSchema: {
      type: "object",
      properties: {
        domain: {
          type: "string",
          description: "Domaine du site à vérifier (ex: amazon.fr, github.com).",
        },
      },
      required: ["domain"],
      additionalProperties: false,
    },
  },
  {
    name: "gpm_login",
    description:
      "Alias historique : préfère vault_request_credentials + vault_inject_password + vault_request_otp pour garder le contrôle complet de chaque étape.",
    inputSchema: {
      type: "object",
      properties: {
        domain: {
          type: "string",
          description: "Domaine exact de la page de connexion ouverte dans Chrome.",
        },
        reason: {
          type: "string",
          description: "Courte explication en français affichée sur le téléphone de l'utilisateur.",
        },
      },
      required: ["domain"],
      additionalProperties: false,
    },
  },
  {
    name: "gpm_signup",
    description:
      "Crée un nouveau compte sur l'onglet Chrome actif avec un mot de passe fort généré hors-LLM et enregistré directement dans le Google Password Manager de l'utilisateur (zéro doublon), après approbation biométrique sur le téléphone.",
    inputSchema: {
      type: "object",
      properties: {
        domain: {
          type: "string",
          description: "Domaine exact de la page d'inscription ouverte dans Chrome.",
        },
        email: {
          type: "string",
          description: "Adresse email ou identifiant proposé pour la création du compte (modifiable par l'utilisateur sur son téléphone).",
        },
        reason: {
          type: "string",
          description: "Courte explication en français affichée sur le téléphone.",
        },
      },
      required: ["domain"],
      additionalProperties: false,
    },
  },
];

function send(msg: Record<string, unknown>): void {
  process.stdout.write(JSON.stringify(msg) + "\n");
}

async function handleToolCall(name: string, args: Record<string, unknown>): Promise<{
  ok: boolean;
  payload: unknown;
}> {
  if (name === "ask_user_choice") {
    const res = await fetch(`${HUB_BASE}/internal/vault/ask-choice`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        title: typeof args.title === "string" ? args.title : "",
        message: typeof args.message === "string" ? args.message : undefined,
        options: Array.isArray(args.options) ? args.options : [],
        secondaryLabel: typeof args.secondaryLabel === "string" ? args.secondaryLabel : undefined,
        allowCancel: typeof args.allowCancel === "boolean" ? args.allowCancel : undefined,
      }),
    });
    const json = (await res.json()) as { ok?: boolean };
    return { ok: res.ok && Boolean(json.ok), payload: json };
  }

  if (name === "vault_request_credentials") {
    const res = await fetch(`${HUB_BASE}/internal/vault/request-credentials`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        domain: typeof args.domain === "string" ? args.domain : "",
        reason: typeof args.reason === "string" ? args.reason : undefined,
        submit: typeof args.submit === "boolean" ? args.submit : undefined,
        tryGpmFirst: typeof args.tryGpmFirst === "boolean" ? args.tryGpmFirst : undefined,
        gpmOnly: typeof args.gpmOnly === "boolean" ? args.gpmOnly : undefined,
        preferredUsername: typeof args.preferredUsername === "string" ? args.preferredUsername : undefined,
      }),
    });
    const json = (await res.json()) as { ok?: boolean };
    return { ok: res.ok && Boolean(json.ok), payload: json };
  }

  if (name === "vault_inject_password") {
    const res = await fetch(`${HUB_BASE}/internal/vault/inject-password`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        domain: typeof args.domain === "string" ? args.domain : "",
        credentialToken: typeof args.credentialToken === "string" ? args.credentialToken : "",
        submit: typeof args.submit === "boolean" ? args.submit : undefined,
      }),
    });
    const json = (await res.json()) as { ok?: boolean };
    return { ok: res.ok && Boolean(json.ok), payload: json };
  }

  if (name === "vault_request_otp") {
    const res = await fetch(`${HUB_BASE}/internal/vault/request-otp`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        domain: typeof args.domain === "string" ? args.domain : "",
        prompt: typeof args.prompt === "string" ? args.prompt : undefined,
        digits: typeof args.digits === "number" ? args.digits : undefined,
        submit: typeof args.submit === "boolean" ? args.submit : undefined,
      }),
    });
    const json = (await res.json()) as { ok?: boolean };
    return { ok: res.ok && Boolean(json.ok), payload: json };
  }

  if (name === "vault_request_push_approval") {
    const res = await fetch(`${HUB_BASE}/internal/vault/request-push`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        domain: typeof args.domain === "string" ? args.domain : "",
        prompt: typeof args.prompt === "string" ? args.prompt : undefined,
        matchCode: typeof args.matchCode === "string" ? args.matchCode : undefined,
      }),
    });
    const json = (await res.json()) as { ok?: boolean };
    return { ok: res.ok && Boolean(json.ok), payload: json };
  }

  if (name === "vault_mark_connected") {
    const res = await fetch(`${HUB_BASE}/internal/vault/mark-connected`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        domain: typeof args.domain === "string" ? args.domain : "",
        url: typeof args.url === "string" ? args.url : undefined,
      }),
    });
    const json = (await res.json()) as { ok?: boolean };
    return { ok: res.ok && Boolean(json.ok), payload: json };
  }

  if (name === "gpm_status") {
    const domain = typeof args.domain === "string" ? args.domain.trim() : "";
    const qs = domain ? `?domain=${encodeURIComponent(domain)}` : "";
    const res = await fetch(`${HUB_BASE}/internal/extensions/gpm${qs}`);
    const json = await res.json();
    return { ok: res.ok, payload: json };
  }

  if (name === "gpm_lookup_domain") {
    const domain = typeof args.domain === "string" ? args.domain.trim() : "";
    const res = await fetch(`${HUB_BASE}/internal/extensions/gpm/lookup?domain=${encodeURIComponent(domain)}`);
    const json = await res.json();
    return { ok: res.ok, payload: json };
  }

  if (name === "gpm_login") {
    const domain = typeof args.domain === "string" ? args.domain : "";
    const reason = typeof args.reason === "string" ? args.reason : undefined;
    const res = await fetch(`${HUB_BASE}/internal/vault/login`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain, reason }),
    });
    const json = (await res.json()) as { ok?: boolean };
    return { ok: res.ok && Boolean(json.ok), payload: json };
  }

  if (name === "gpm_signup") {
    const domain = typeof args.domain === "string" ? args.domain : "";
    const email = typeof args.email === "string" ? args.email : undefined;
    const reason = typeof args.reason === "string" ? args.reason : undefined;
    const res = await fetch(`${HUB_BASE}/internal/vault/signup`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ domain, email, reason }),
    });
    const json = (await res.json()) as { ok?: boolean };
    return { ok: res.ok && Boolean(json.ok), payload: json };
  }

  return { ok: false, payload: { error: `Unknown tool: ${name}` } };
}

async function handleRequest(req: RpcRequest): Promise<void> {
  const { id, method, params } = req;
  if (!method || id === undefined || id === null) return;

  try {
    if (method === "initialize") {
      const clientProto = typeof params?.protocolVersion === "string" ? params.protocolVersion : "2024-11-05";
      send({
        jsonrpc: "2.0",
        id,
        result: {
          protocolVersion: clientProto,
          capabilities: { tools: {} },
          serverInfo: { name: "dot-gpm-vault", version: "2.0.0" },
        },
      });
      return;
    }

    if (method === "ping") {
      send({ jsonrpc: "2.0", id, result: {} });
      return;
    }

    if (method === "tools/list") {
      send({ jsonrpc: "2.0", id, result: { tools: TOOLS } });
      return;
    }

    if (method === "tools/call") {
      const toolName = typeof params?.name === "string" ? params.name : "";
      const toolArgs = (params?.arguments && typeof params.arguments === "object"
        ? params.arguments
        : {}) as Record<string, unknown>;
      const outcome = await handleToolCall(toolName, toolArgs);
      send({
        jsonrpc: "2.0",
        id,
        result: {
          content: [{ type: "text", text: JSON.stringify(outcome.payload) }],
          isError: !outcome.ok,
        },
      });
      return;
    }

    send({ jsonrpc: "2.0", id, error: { code: -32601, message: `Method not found: ${method}` } });
  } catch (err) {
    send({
      jsonrpc: "2.0",
      id,
      error: { code: -32000, message: err instanceof Error ? err.message : String(err) },
    });
  }
}

const rl = readline.createInterface({ input: process.stdin, crlfDelay: Infinity });
rl.on("line", (line) => {
  const trimmed = line.trim();
  if (!trimmed) return;
  try {
    const parsed = JSON.parse(trimmed) as RpcRequest;
    void handleRequest(parsed);
  } catch {
    // Ignore malformed stdin line
  }
});
