import { zodResolver } from '@hookform/resolvers/zod';
import { useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { ScrollView, StyleSheet } from 'react-native';
import { Button, HelperText, Text, TextInput } from 'react-native-paper';
import { z } from 'zod';

import { ApiError } from '@/api/client';
import { createRaffle } from '@/api/raffles';
import { RequireRole } from '@/components/require-role';
import { dateMaskToISO, formatDateMask, todayDateMask } from '@/utils/format';

const schema = z.object({
  name: z.string().trim().min(1, 'Informe o nome do sorteio'),
  startDate: z.string().min(1, 'Informe a data inicial'),
  endDate: z.string().min(1, 'Informe a data final'),
  couponValue: z.string().min(1, 'Informe o valor de cada cupom'),
});

type FormData = z.infer<typeof schema>;

function NewRaffleForm() {
  const queryClient = useQueryClient();
  const [submitting, setSubmitting] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);

  const {
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<FormData>({
    resolver: zodResolver(schema),
    defaultValues: { name: '', startDate: todayDateMask(), endDate: todayDateMask(), couponValue: '' },
  });

  const onSubmit = async (data: FormData) => {
    const startDate = dateMaskToISO(data.startDate);
    const endDate = dateMaskToISO(data.endDate);
    if (!startDate || !endDate) {
      setServerError('Informe as datas no formato DD/MM/AAAA');
      return;
    }
    if (endDate < startDate) {
      setServerError('A data final não pode ser anterior à data inicial');
      return;
    }
    const couponValue = Number(data.couponValue.replace(',', '.'));
    if (!couponValue || couponValue <= 0) {
      setServerError('Informe um valor de cupom válido');
      return;
    }
    setSubmitting(true);
    setServerError(null);
    try {
      const raffle = await createRaffle({ name: data.name.trim(), startDate, endDate, couponValue });
      await queryClient.invalidateQueries({ queryKey: ['raffles'] });
      router.replace(`/raffles/${raffle.id}`);
    } catch (error) {
      setServerError(error instanceof ApiError ? error.message : 'Não foi possível criar o sorteio.');
    } finally {
      setSubmitting(false);
    }
  };

  const dateField = (name: 'startDate' | 'endDate', label: string) => (
    <>
      <Controller
        control={control}
        name={name}
        render={({ field: { onChange, onBlur, value } }) => (
          <TextInput
            label={label}
            mode="outlined"
            placeholder="DD/MM/AAAA"
            keyboardType="number-pad"
            maxLength={10}
            onBlur={onBlur}
            onChangeText={(text) => onChange(formatDateMask(text))}
            value={value}
            style={styles.input}
            error={!!errors[name]}
          />
        )}
      />
      <HelperText type="error" visible={!!errors[name]}>
        {errors[name]?.message}
      </HelperText>
    </>
  );

  return (
    <ScrollView contentContainerStyle={styles.container}>
      <Text variant="headlineSmall" style={styles.title}>
        Novo sorteio
      </Text>
      <Text variant="bodyMedium" style={styles.muted}>
        As vendas do período (exceto canceladas) são somadas por celular do cliente. Cada vez que a soma atinge o valor do
        cupom, o cliente ganha um número para o sorteio.
      </Text>

      <Controller
        control={control}
        name="name"
        render={({ field: { onChange, onBlur, value } }) => (
          <TextInput
            label="Nome do sorteio"
            mode="outlined"
            onBlur={onBlur}
            onChangeText={onChange}
            value={value}
            style={styles.input}
            error={!!errors.name}
          />
        )}
      />
      <HelperText type="error" visible={!!errors.name}>
        {errors.name?.message}
      </HelperText>

      {dateField('startDate', 'Data inicial')}
      {dateField('endDate', 'Data final')}

      <Controller
        control={control}
        name="couponValue"
        render={({ field: { onChange, onBlur, value } }) => (
          <TextInput
            label="Valor de cada cupom (R$)"
            mode="outlined"
            keyboardType="decimal-pad"
            onBlur={onBlur}
            onChangeText={onChange}
            value={value}
            style={styles.input}
            error={!!errors.couponValue}
          />
        )}
      />
      <HelperText type="error" visible={!!errors.couponValue}>
        {errors.couponValue?.message}
      </HelperText>

      <HelperText type="error" visible={!!serverError}>
        {serverError}
      </HelperText>

      <Button mode="contained" onPress={handleSubmit(onSubmit)} loading={submitting} disabled={submitting} style={styles.button}>
        Criar sorteio
      </Button>
    </ScrollView>
  );
}

export default function NewRaffleScreen() {
  return (
    <RequireRole role="ADMIN">
      <NewRaffleForm />
    </RequireRole>
  );
}

const styles = StyleSheet.create({
  container: { padding: 24 },
  title: { marginBottom: 8 },
  muted: { opacity: 0.7, marginBottom: 8 },
  input: { marginTop: 8 },
  button: { marginTop: 16, marginBottom: 32 },
});
