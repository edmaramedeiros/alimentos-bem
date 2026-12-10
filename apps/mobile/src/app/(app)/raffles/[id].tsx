import { useQuery, useQueryClient } from '@tanstack/react-query';
import { router, useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { ScrollView, StyleSheet, View } from 'react-native';
import { ActivityIndicator, Button, Card, Dialog, HelperText, List, Portal, Text } from 'react-native-paper';

import { ApiError } from '@/api/client';
import { deleteRaffle, drawRaffle, getRaffle } from '@/api/raffles';
import type { RaffleDraw } from '@/api/types';
import { RequireRole } from '@/components/require-role';
import { formatCurrencyBRL, formatDateBR, formatDateTimeBR } from '@/utils/format';

function RaffleDetail() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const queryClient = useQueryClient();
  const raffleQuery = useQuery({ queryKey: ['raffles', id], queryFn: () => getRaffle(id) });

  const [lastDraw, setLastDraw] = useState<RaffleDraw | null>(null);
  const [drawing, setDrawing] = useState(false);
  const [confirmFirstDraw, setConfirmFirstDraw] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [deleting, setDeleting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (raffleQuery.isLoading) {
    return (
      <View style={styles.center}>
        <ActivityIndicator />
      </View>
    );
  }

  if (raffleQuery.error || !raffleQuery.data) {
    return (
      <View style={styles.center}>
        <Text>Não foi possível carregar o sorteio.</Text>
      </View>
    );
  }

  const { raffle, totalCoupons, participants, draws } = raffleQuery.data;
  const remainingCoupons = totalCoupons - draws.length;

  const runDraw = async () => {
    setConfirmFirstDraw(false);
    setDrawing(true);
    setError(null);
    try {
      const draw = await drawRaffle(id);
      setLastDraw(draw);
      await queryClient.invalidateQueries({ queryKey: ['raffles'] });
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Não foi possível realizar o sorteio.');
    } finally {
      setDrawing(false);
    }
  };

  const onDrawPress = () => {
    // O primeiro sorteio congela os cupons: confirma antes, porque depois não dá mais para mudar.
    if (!raffle.couponsFrozen) {
      setConfirmFirstDraw(true);
    } else {
      runDraw();
    }
  };

  const runDelete = async () => {
    setDeleting(true);
    setError(null);
    try {
      await deleteRaffle(id);
      await queryClient.invalidateQueries({ queryKey: ['raffles'] });
      router.replace('/raffles');
    } catch (err) {
      setConfirmDelete(false);
      setError(err instanceof ApiError ? err.message : 'Não foi possível excluir o sorteio.');
    } finally {
      setDeleting(false);
    }
  };

  return (
    <ScrollView contentContainerStyle={styles.container}>
      <Text variant="headlineSmall">{raffle.name}</Text>
      <Text variant="bodyMedium" style={styles.muted}>
        {formatDateBR(raffle.startDate)} a {formatDateBR(raffle.endDate)} · 1 cupom a cada {formatCurrencyBRL(raffle.couponValue)}
      </Text>

      <Card style={styles.card}>
        <Card.Content style={styles.drawContent}>
          {totalCoupons > 0 ? (
            <Text variant="bodyMedium" style={styles.muted}>
              Números possíveis: 1 a {totalCoupons} · {participants.length} participante{participants.length === 1 ? '' : 's'}
            </Text>
          ) : (
            <Text variant="bodyMedium" style={styles.muted}>
              Nenhum cliente atingiu o valor de um cupom nesse período.
            </Text>
          )}

          {lastDraw && (
            <View style={styles.result}>
              <Text variant="titleMedium">Cupom sorteado</Text>
              <Text variant="displayMedium" style={styles.resultNumber}>
                Nº {lastDraw.couponNumber}
              </Text>
              <Text variant="titleMedium">Celular com final</Text>
              <Text variant="displayLarge" style={styles.resultNumber}>
                {lastDraw.phoneLastDigits}
              </Text>
            </View>
          )}

          <Button
            mode="contained"
            icon="dice-multiple"
            onPress={onDrawPress}
            loading={drawing}
            disabled={drawing || remainingCoupons <= 0}
            style={styles.drawButton}
          >
            {draws.length === 0 ? 'Realizar sorteio' : 'Sortear novamente'}
          </Button>
          <HelperText type="error" visible={!!error}>
            {error}
          </HelperText>
        </Card.Content>
      </Card>

      {draws.length > 0 && (
        <Card style={styles.card}>
          <Card.Title title="Números sorteados" />
          <Card.Content>
            {draws.map((draw, index) => (
              <List.Item
                key={draw.id}
                title={`${index + 1}º · Cupom nº ${draw.couponNumber} · final ${draw.phoneLastDigits}`}
                description={`${draw.customerName} · ${formatDateTimeBR(draw.drawnAt)}`}
              />
            ))}
          </Card.Content>
        </Card>
      )}

      <Card style={styles.card}>
        <Card.Title
          title="Cupons por cliente"
          subtitle={raffle.couponsFrozen ? 'Lista congelada no primeiro sorteio' : 'Prévia — atualiza conforme as vendas até o primeiro sorteio'}
        />
        <Card.Content>
          {participants.length === 0 ? (
            <Text style={styles.muted}>Nenhum participante.</Text>
          ) : (
            participants.map((p) => (
              <List.Item
                key={`${p.firstCoupon}`}
                title={`${p.customerName} · final ${p.phoneLastDigits}`}
                description={`${formatCurrencyBRL(p.totalAmount)} em compras · ${p.couponCount} cupom${p.couponCount === 1 ? '' : 's'}`}
                right={() => (
                  <Text style={styles.range}>
                    {p.firstCoupon === p.lastCoupon ? `Nº ${p.firstCoupon}` : `Nº ${p.firstCoupon} a ${p.lastCoupon}`}
                  </Text>
                )}
              />
            ))
          )}
        </Card.Content>
      </Card>

      {draws.length === 0 && (
        <Button textColor="#b3261e" onPress={() => setConfirmDelete(true)} style={styles.deleteButton}>
          Excluir sorteio
        </Button>
      )}

      <Portal>
        <Dialog visible={confirmFirstDraw} onDismiss={() => setConfirmFirstDraw(false)}>
          <Dialog.Title>Realizar o primeiro sorteio?</Dialog.Title>
          <Dialog.Content>
            <Text>
              Os {totalCoupons} cupons serão congelados agora. Vendas lançadas ou alteradas depois disso não mudam mais os
              números deste sorteio.
            </Text>
          </Dialog.Content>
          <Dialog.Actions>
            <Button onPress={() => setConfirmFirstDraw(false)}>Cancelar</Button>
            <Button onPress={runDraw}>Sortear</Button>
          </Dialog.Actions>
        </Dialog>
      </Portal>

      <Portal>
        <Dialog visible={confirmDelete} onDismiss={() => setConfirmDelete(false)}>
          <Dialog.Title>Excluir sorteio?</Dialog.Title>
          <Dialog.Content>
            <Text>O sorteio "{raffle.name}" será excluído.</Text>
          </Dialog.Content>
          <Dialog.Actions>
            <Button onPress={() => setConfirmDelete(false)} disabled={deleting}>
              Cancelar
            </Button>
            <Button onPress={runDelete} loading={deleting} disabled={deleting} textColor="#b3261e">
              Excluir
            </Button>
          </Dialog.Actions>
        </Dialog>
      </Portal>
    </ScrollView>
  );
}

export default function RaffleDetailScreen() {
  return (
    <RequireRole role="ADMIN">
      <RaffleDetail />
    </RequireRole>
  );
}

const styles = StyleSheet.create({
  container: { padding: 24, paddingBottom: 48 },
  center: { flex: 1, alignItems: 'center', justifyContent: 'center' },
  muted: { opacity: 0.7, marginTop: 4 },
  card: { marginTop: 16 },
  drawContent: { alignItems: 'center' },
  result: { alignItems: 'center', marginTop: 16 },
  resultNumber: { fontWeight: '700', marginBottom: 8 },
  drawButton: { marginTop: 16 },
  range: { alignSelf: 'center', fontWeight: '600' },
  deleteButton: { marginTop: 16, alignSelf: 'flex-start' },
});
