import AppetiseShopperModule from './AppetiseShopperModule';

export type AppetiseConfiguration = {
  partner: string;
  countryCode?: string;
  apiBase?: string;
  hostedPage?: string;
  debug?: boolean;
};

export function configure(configuration: AppetiseConfiguration): Promise<void> {
  return AppetiseShopperModule.configure(configuration);
}

export function preload(): Promise<void> {
  return AppetiseShopperModule.preload();
}

export function open(raw: string[]): Promise<void> {
  return AppetiseShopperModule.open(raw);
}
