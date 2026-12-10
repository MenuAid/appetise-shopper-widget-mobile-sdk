import * as Appetise from '@menuaid/appetise-shopper-react-native';
import { useEffect } from 'react';
import { Text, View } from 'react-native';

const partner = process.env.EXPO_PUBLIC_APPETISE_PARTNER ?? 'example-partner';

export default function App() {
  useEffect(() => {
    let timer: ReturnType<typeof setTimeout> | undefined;
    (async () => {
      await Appetise.configure({
        partner,
        // An unset or empty variable keeps the SDK's default.
        hostedPage: process.env.EXPO_PUBLIC_APPETISE_HOSTED_PAGE || undefined,
        apiBase: process.env.EXPO_PUBLIC_APPETISE_API_BASE || undefined,
        debug: true,
      });
      await Appetise.preload();
      timer = setTimeout(() => {
        Appetise.open(['400g spaghetti', '2 cloves garlic']).catch(console.error);
      }, 6000);
    })().catch(console.error);
    return () => clearTimeout(timer);
  }, []);

  return (
    <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center' }}>
      <Text>Configured partner {partner}</Text>
    </View>
  );
}
