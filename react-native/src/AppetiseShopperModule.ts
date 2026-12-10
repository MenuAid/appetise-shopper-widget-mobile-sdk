import { NativeModule, requireNativeModule } from 'expo';

import type { AppetiseConfiguration } from './index';

declare class AppetiseShopperModule extends NativeModule {
  configure(configuration: AppetiseConfiguration): Promise<void>;
  preload(): Promise<void>;
  open(raw: string[]): Promise<void>;
}

export default requireNativeModule<AppetiseShopperModule>('AppetiseShopper');
