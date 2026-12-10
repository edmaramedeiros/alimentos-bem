import { apiRequest } from '@/api/client';
import type { RaffleDetail, RaffleDraw, RaffleSummary } from '@/api/types';

export function listRaffles(): Promise<RaffleSummary[]> {
  return apiRequest<RaffleSummary[]>('/api/raffles');
}

export type CreateRaffleInput = {
  name: string;
  startDate: string;
  endDate: string;
  couponValue: number;
};

export function createRaffle(input: CreateRaffleInput): Promise<RaffleSummary> {
  return apiRequest<RaffleSummary>('/api/raffles', { method: 'POST', body: input });
}

export function getRaffle(id: string): Promise<RaffleDetail> {
  return apiRequest<RaffleDetail>(`/api/raffles/${id}`);
}

export function drawRaffle(id: string): Promise<RaffleDraw> {
  return apiRequest<RaffleDraw>(`/api/raffles/${id}/draws`, { method: 'POST' });
}

export function deleteRaffle(id: string): Promise<void> {
  return apiRequest<void>(`/api/raffles/${id}`, { method: 'DELETE' });
}
