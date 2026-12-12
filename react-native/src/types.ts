// The native SDKs' types, as TypeScript. Names and shapes follow `ios/Sources` and `android/sdk`.

export type AppetiseConfiguration = {
  partner: string;
  /** `NZ` or `AU`. Worked out from the device's timezone when unset. */
  countryCode?: string;
  apiBase?: string;
  hostedPage?: string;
  debug?: boolean;
};

/** A free-text line, or a name with an optional quantity and unit. */
export type AppetiseIngredient =
  | { raw: string; name?: never; quantity?: never; unit?: never }
  | { name: string; quantity?: number; unit?: string; raw?: never };

/** A recipe from its parts, or from its text. `externalRef` is the partner's own reference. */
export type AppetiseRecipe =
  | {
      name: string;
      ingredients: AppetiseIngredient[];
      externalRef: string;
      servings?: number;
      imageUrl?: string;
      text?: never;
    }
  | {
      text: string;
      externalRef: string;
      name?: string;
      ingredients?: never;
      servings?: never;
      imageUrl?: never;
    };

/** Why `open` would not draw right now. The same values as the web SDK's `ready()`. */
export type AppetiseNotReadyReason =
  'config_unresolved' | 'no_country' | 'disabled' | 'partner_unconfirmed' | 'no_stores';

export type AppetiseReadiness = {
  /** True only when `open` right now would draw. Gate the button on it. */
  isReady: boolean;
  /** Why not, once the page has answered. */
  notReadyReason: AppetiseNotReadyReason | null;
};

/** A widget event's payload, as the web SDK sends it. */
export type AppetiseEventPayload = Record<string, unknown>;

export type Subscription = { remove(): void };
