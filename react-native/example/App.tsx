import * as Appetise from '@menuaid/appetise-shopper-react-native';
import { useEffect, useState } from 'react';
import { Button, ScrollView, Text, View } from 'react-native';

const partner = process.env.EXPO_PUBLIC_APPETISE_PARTNER ?? 'example-partner';

Appetise.configure({
  partner,
  // An unset or empty variable keeps the SDK's default.
  hostedPage: process.env.EXPO_PUBLIC_APPETISE_HOSTED_PAGE || undefined,
  apiBase: process.env.EXPO_PUBLIC_APPETISE_API_BASE || undefined,
  debug: true,
});

// A temporary test screen for the native module. T5 replaces it with the recipe screen.
export default function App() {
  const [readiness, setReadiness] = useState<Appetise.AppetiseReadiness>();
  const [log, setLog] = useState<string[]>([]);

  useEffect(() => {
    const append = (line: string) => setLog((lines) => [...lines, line]);
    Appetise.getReadiness().then(setReadiness, console.error);
    const subscriptions = [
      Appetise.onReadinessChange((next) => {
        setReadiness(next);
        append(`readiness ${JSON.stringify(next)}`);
      }),
      ...['embed_opened', 'embed_error', 'embed_checkout_started'].map((event) =>
        Appetise.addListener(event, (payload) => append(`${event} ${JSON.stringify(payload)}`))
      ),
    ];
    return () => subscriptions.forEach((subscription) => subscription.remove());
  }, []);

  return (
    <View style={{ flex: 1, paddingTop: 80, paddingHorizontal: 20, gap: 8 }}>
      <Text>Partner {partner}</Text>
      <Text testID="readiness">Readiness {JSON.stringify(readiness)}</Text>
      <Button
        title="Open ingredients"
        disabled={!readiness?.isReady}
        onPress={() =>
          Appetise.open(
            [{ raw: '400g spaghetti' }, { name: 'garlic', quantity: 2, unit: 'cloves' }],
            'example-list'
          )
        }
      />
      <Button
        title="Open recipe"
        disabled={!readiness?.isReady}
        onPress={() =>
          Appetise.openRecipe({
            name: 'Spaghetti aglio e olio',
            ingredients: [{ raw: '400g spaghetti' }, { raw: '4 cloves garlic' }],
            externalRef: 'example-recipe',
          })
        }
      />
      <Button
        title="Bad input"
        onPress={() => {
          try {
            Appetise.open([{ raw: 'x', name: 'y' } as never]);
          } catch (error) {
            setLog((lines) => [...lines, `error ${(error as Error).message}`]);
          }
        }}
      />
      <ScrollView testID="log">
        {log.map((line, index) => (
          <Text key={index} style={{ fontSize: 11 }}>
            {line}
          </Text>
        ))}
      </ScrollView>
    </View>
  );
}
