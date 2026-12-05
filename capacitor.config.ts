import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'com.dani.nocturne',
  appName: 'NocturneMusic',
  webDir: 'www',
  android: {
    allowMixedContent: false
  }
};

export default config;
