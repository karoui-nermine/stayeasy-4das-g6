import { Injectable } from '@angular/core';

export interface PromoReward {
  code: string;
  discountPercent: number;
  destination: string;
}

const DISCOUNTS: ReadonlyMap<string, number> = new Map([
  ['ESCAPE10', 10],
  ['ESCAPE15', 15],
  ['ESCAPE20', 20],
]);

const STORAGE_KEY = 'stayeasy.promoReward';

@Injectable({ providedIn: 'root' })
export class PromotionService {
  get currentReward(): PromoReward | null {
    const stored = sessionStorage.getItem(STORAGE_KEY);
    if (!stored) return null;

    try {
      const reward = JSON.parse(stored) as PromoReward;
      if (this.discountPercent(reward.code) !== reward.discountPercent ||
          typeof reward.destination !== 'string') {
        sessionStorage.removeItem(STORAGE_KEY);
        return null;
      }
      return reward;
    } catch {
      sessionStorage.removeItem(STORAGE_KEY);
      return null;
    }
  }

  discountPercent(code: string): number | null {
    return DISCOUNTS.get(code.trim().toUpperCase()) ?? null;
  }

  save(reward: PromoReward): void {
    if (this.discountPercent(reward.code) !== reward.discountPercent) {
      throw new Error('Code promotionnel non reconnu.');
    }
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(reward));
  }

  consume(code: string): void {
    if (this.currentReward?.code === code.trim().toUpperCase()) {
      sessionStorage.removeItem(STORAGE_KEY);
    }
  }
}
