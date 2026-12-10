import { useQuery, useQueryClient } from '@tanstack/react-query';
import { router, useFocusEffect } from 'expo-router';
import { useCallback } from 'react';
import { FlatList, StyleSheet, View } from 'react-native';
import { ActivityIndicator, Chip, FAB, List, Text } from 'react-native-paper';

import { listRaffles } from '@/api/raffles';
import { RequireRole } from '@/components/require-role';
import { formatCurrencyBRL, formatDateBR } from '@/utils/format';

function RafflesList() {
  const queryClient = useQueryClient();
  const { data, isLoading, error } = useQuery({ queryKey: ['raffles'], queryFn: listRaffles });

  useFocusEffect(
    useCallback(() => {
      queryClient.invalidateQueries({ queryKey: ['raffles'] });
    }, [queryClient])
  );

  if (isLoading) {
    return (
      <View style={styles.center}>
        <ActivityIndicator />
      </View>
    );
  }

  if (error) {
    return (
      <View style={styles.center}>
        <Text>Não foi possível carregar os sorteios.</Text>
      </View>
    );
  }

  return (
    <View style={styles.container}>
      <Text variant="headlineSmall" style={styles.title}>
        Sorteios
      </Text>
      <FlatList
        data={data ?? []}
        keyExtractor={(item) => item.id}
        renderItem={({ item }) => (
          <List.Item
            title={item.name}
            description={`${formatDateBR(item.startDate)} a ${formatDateBR(item.endDate)} · 1 cupom a cada ${formatCurrencyBRL(item.couponValue)}`}
            onPress={() => router.push(`/raffles/${item.id}`)}
            right={() =>
              item.couponsFrozen ? (
                <Chip compact style={styles.chip}>
                  Sorteio iniciado
                </Chip>
              ) : null
            }
          />
        )}
        ListEmptyComponent={<Text style={styles.empty}>Nenhum sorteio criado ainda.</Text>}
        contentContainerStyle={styles.listContent}
      />
      <FAB icon="plus" style={styles.fab} label="Novo sorteio" onPress={() => router.push('/raffles/new')} />
    </View>
  );
}

export default function RafflesScreen() {
  return (
    <RequireRole role="ADMIN">
      <RafflesList />
    </RequireRole>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1 },
  title: { padding: 24, paddingBottom: 8 },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center' },
  chip: { alignSelf: 'center' },
  empty: { textAlign: 'center', marginTop: 32, opacity: 0.6 },
  listContent: { paddingBottom: 96 },
  fab: { position: 'absolute', right: 16, bottom: 16 },
});
