# Share Market King — Approved Game Specification

**Version:** 2.0  
**Status:** Approved by product owner  
**Tagline:** Rule the Market. Become the King.

This document records the approved baseline. The original ToySmart rulebook and the approved Version 2.0 decisions govern any detail not expanded here. Do not infer or silently change a rule. Any proposed rule change requires explicit approval.

## 1. Game setup

- Android portrait game; English, Hindi and Gujarati.
- Modes: offline Pass & Play, single player against AI, and online multiplayer.
- 2–10 players. Default game length: 9 Bargain Periods; host chooses 3–15.
- Each player starts with ₹500 and zero shares.
- Maximum holding: 200 shares per player per company.
- All original amounts and quantities are scaled down by 1,000, except Rights Issue price, which remains ₹10.
- Trading is through the broker only; no direct player-to-player trades.
- No shared broker inventory limit and no per-transaction quantity limit.

## 2. Companies and opening prices

| Company | Opening price |
|---|---:|
| Idea | ₹10 |
| Kotak Bank | ₹25 |
| Tata Motors | ₹40 |
| ONGC | ₹50 |
| HAL | ₹60 |
| L&T | ₹75 |
| Reliance | ₹90 |

Use the latest official company logos throughout the app.

## 3. Bargain Period and transactions

- Each Bargain Period has exactly 3 rounds.
- Each player has 1 transaction per round.
- A transaction is one buy, one sell, one eligible special-card play, or Pass.
- Pass consumes the transaction.
- One company and one action per transaction. Actions involving two companies require two transactions.
- Buying and selling the same company in one period is allowed, but each is a separate transaction; order is the player's choice.
- Invalid quantities are rejected without consuming a transaction and can be corrected.
- Orders can be cancelled before confirmation.
- Successful buys and sells require confirmation showing company/logo, action, quantity, price per share and total.
- Each player receives 10 private information cards once per Bargain Period, covering all 3 rounds. They may consult them freely without using a transaction. Online cards remain private from all other players, including the host.
- Discarded cards are reused; the deck is replenished and reshuffled each period.

## 4. Share-price cards

Movement types per company:

| Company | Movement types |
|---|---|
| Idea | ±5, ±5, ±10 |
| Kotak Bank | ±5, ±10, ±10, ±15 |
| Tata Motors | ±5, ±10, ±10, ±15 |
| ONGC | ±5, ±10, ±15, ±20 |
| HAL | ±5, ±10, ±15, ±15, ±20 |
| L&T | ±5, ±10, ±15, ±20, ±25 |
| Reliance | ±5, ±10, ±15, ±20, ±25, ±30 |

There are 62 movement types. Use 2 copies of each type for 2–6 players (124 cards), and 4 copies for 7–10 players (248 cards).

## 5. Currency cards

- +10% and -10%; 4 of each for 2–6 players, 8 of each for 7–10 players.
- Sum the card values at settlement. Net positive: each player receives +10% of cash in hand. Net negative: each player pays 10%. Net zero: no change.
- Round the adjustment to the nearest ₹5.

## 6. Special cards

Four types: Share Suspended, Loan Stock Matured (also called Bank Loan; these names mean the same card), Debenture and Rights Issue. Use 2 copies of each for 2–6 players (8 total), and 4 copies each for 7–10 players (16 total).

### Loan Stock Matured / Bank Loan
Play during the player's own transaction and receive ₹100. Playing the card and claiming the cash is one transaction. It must be used in the period dealt and cannot be retained.

### Rights Issue
- Cardholder chooses one company.
- Entitlement is one additional share per 2 shares held, rounded down; calculate holdings when the card is played.
- Price is ₹10 per additional share.
- Cardholder has first priority. Other eligible shareholders whose turns are still pending in the same round receive the same opportunity. Players whose turns have passed cannot participate.
- Opportunity expires at the end of that round; no carry-over.
- Cardholder's play and purchase use one transaction. Each other eligible shareholder accepting entitlement also uses one transaction from their own allocation for that round.
- Buy any quantity up to entitlement and affordability; buying fewer is allowed. A player already at 200 shares is ineligible.
- If supply/availability is insufficient, cardholder has priority, then other eligible shareholders in turn order; unfulfilled entitlement is lost.

### Debenture
Player must hold shares in an insolvent company. They may choose one such company and redeem all their shares in that company at its original opening price. Playing and redemption consume one transaction.

### Share Suspended
Played only after all transactions in the Bargain Period are complete; it does not consume a trading transaction.
- A solvent company is frozen at its previous closing price during the next Bargain Period. Players may still trade it. At the end of that next period its price movement cards apply normally, with the result taking effect in the following period.
- An insolvent company at ₹0 is restored to its original opening price and remains at that price during the next Bargain Period. Players may trade it. At the end of that period normal movements determine the following price.
- Multiple cards may suspend different companies; suspension lasts one period.

## 7. Insolvency

- A price at or below zero makes a company insolvent; price is floored at ₹0 and never negative.
- An insolvent company cannot be bought or sold during the next Bargain Period.
- Debenture redemption is an exception. Share Suspended restores an insolvent company to its original opening price.
- At the end of the restricted period, positive movements can restore solvency. If the resulting price is above ₹0, the company becomes solvent automatically; otherwise it remains insolvent at ₹0.

## 8. Chairman and Director

- Chairman: 100 or more shares. Director: 50–99 shares.
- At settlement, Chairman reviews all revealed price cards for their company and may remove any one card, positive or negative, from the calculation.
- Director may remove one card from their own hand; it is excluded from calculation. Chairman may overrule the Director.
- Only one card per company per Bargain Period may be removed; Chairman has final authority.
- Decisions occur before price calculation. Cards are grouped by company and sorted from most negative to most positive for selection.
- Eligibility is recalculated immediately after relevant share transactions. Falling below a threshold immediately loses the role/power; the next eligible holder takes over.
- Chairman tie-break: first to reach the threshold. Director tie-break: higher holding, then first to reach.

## 9. Settlement sequence

1. Complete all 3 rounds.
2. Reveal relevant share-price cards.
3. Group by company.
4. Sort most negative to most positive.
5. Director/Chairman decisions.
6. Apply Chairman override.
7. Remove the selected card.
8. Calculate company net movements and update prices, respecting insolvency and Share Suspended.
9. Reveal and resolve currency cards.
10. Resolve Share Suspended and other applicable special-card effects according to their defined timing.
11. Record results in shared market history.

Share Suspended is played only after all transactions. Preserve the approved timing and one-period effect; do not reorder its resolution casually.

## 10. Turn order

- First period's starting player is selected randomly.
- Each subsequent period rotates the starting player clockwise by one position.
- Players act clockwise in every round.

## 11. Screens and information visibility

### Trading floor
All 7 companies are visible together. Each shows logo, name, current price, green up/red down arrow for latest movement, every player's shareholding in that company (including zero holdings, with the active player identified), and insolvency status. Do not show opening price or percentage change on the floor. Tapping a company opens its historical price chart.

### Portfolio
Private to its owner. Show each company's shares, current price and total value, plus available cash, total portfolio value and total wealth.

### Personal transaction history
Private, chronological record of buys, sells, Bank Loan, Rights Issue and Debenture, with period/round, quantity, price and cash impact.

### Shared market history
Visible to all: price movements, insolvency/recovery, Share Suspended, currency adjustment and settlement results.

## 12. Multiplayer, disconnect and persistence

- Online host creates a room; room code and direct invite link can be shared through WhatsApp or other apps.
- Maximum 10 players. Host selects game duration and capacity. Players preferably use their own devices.
- Pass & Play uses one device with privacy handover.
- Disconnected player has 60 seconds to reconnect. After timeout, pending transaction automatically becomes Pass; game proceeds and no recovery is allowed later.
- Persist complete game state: cash, holdings, prices, insolvency, cards/deck, period/round, active player, transactions remaining, roles, transaction and market histories, pending effects, suspension and game configuration.

## 13. Accounts, AI, stats and experience

- Google Sign-In primary; guest mode with local progress and later account linking.
- Username, photo/avatar, player stats and history.
- AI follows exactly the same rules as human players and acts without unnecessary delay.
- Lifetime stats: games played/won/win rate, highest/average wealth, best company investments, total profit and longest streak.
- Global leaderboards: most wins, win rate, highest single-game wealth and overall performance.
- Completed-game history: date, duration, players, final cash, holdings, portfolio value, wealth, rank, winner(s), transaction history, period results and price movements.
- Notifications: turn, game events and resume; background notifications subject to Android permissions.
- Sound and haptics independently configurable for buy/sell, price update, card reveal, turn and victory.
- Free initially, no ads at launch; architecture may support future ads but never paid advantage.
- White default UI, dark navy navigation, green up/red down, optional dark mode, uncluttered screens.

## 14. Localization and onboarding

English, Hindi and Gujarati. Translate UI, cards, rules, tutorial, notifications and events. Include an interactive tutorial and full rulebook in all three languages.

## 15. Non-negotiable implementation principles

1. This approved specification is the single source of truth.
2. One central rules engine is shared by offline, AI and online play.
3. No separate inconsistent rule implementations.
4. Private information stays private, including from the host.
5. Save and restore the complete game state.
6. Validate actions and card eligibility against authoritative state.
7. Prevent duplicate transaction execution after disconnect/reconnect.
8. Keep the UI simple and uncluttered.
9. Test all seven companies, all card types, player counts and insolvency scenarios.
10. No rule changes without explicit approval.
