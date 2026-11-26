**Cairo University**  
**Faculty of Computers and Information** 

**CS352**

**Software Engineering II**

Phase 1

TA: Hager Mahmoud

# 	**TEAM**

| Name | ID |
| :---: | :---: |
| Mohamed Mahmoud Kamal | 20240526 |
| Rahma Yasser Musa | 20240190 |
| Dima Adel Abdullah | 20240183 |
| Eman Hosny Hassan | 20240102 |

## 

## 

## **Problem Summary** 

PayLink is a company in Egypt, similar to Fawry or Vodafone Cash. Customers pay utility bills (electricity, water, mobile, internet) from a digital wallet, through the mobile app or through agents, who are small shops with a PayLink terminal. PayLink earns a small fee on each payment and pays commission to agents.

Because PayLink holds customers' money, the system must be correct: no double charges, no charges for payments the biller never received, and no negative balances. To pay a bill, the system checks limits, gets the bill from the biller, adds the fee, runs fraud checks, holds the money, sends the payment, then confirms it and notifies the customer. Every step can fail, for example when a biller is slow, refuses the payment, or sends the same confirmation twice, and the system must recover safely.

Our job is to build this backend so that adding a new biller or changing a biller's API affects only that biller's integration, and so that it is ready for the busiest day of the month.

## **StakeHolders**

| Stakeholder | Who they are | What they need |
| :---: | :---: | :---: |
| **Customer** | Person who pays bills from a wallet | Fast, safe payments, a correct balance, clear messages when something fails |
| **Agent** | Shop owner with a PayLink terminal | To pay on behalf of customers and receive commission |
| **Admin** | PayLink staff who configure the system | To manage billers, fees and limits, and see daily totals |
| **Support employee** | Staff who investigate problems | To search a payment and its history, block or unblock accounts, and review refunds |
| **Biller** | Utility companies (electricity, water, mobile, internet) | To be paid fast and correctly, and to match their records with PayLink's |
| **Management** | PayLink's company leaders | A backend that is correct with money, easy to extend with new billers, and ready for the busiest day of the month |

## 

## **Non Functional Requirements**

| QA1 | Correctness |
| :---- | :---- |
| **Source/Actor** | **Customer or mobile app / agent terminal** |
| **Stimulus/Action** | Sends duplicate payment requests or sends 2 payments at the same time when the wallet only has enough money for 1 |
| **Artifact** | Payment Processing and Wallet/Ledger logic |
| **Environment** | Normal or concurrent load against one wallet with exact decimal balance rules |
| **Response** | Duplicate requests return the first result once; concurrent requests allow at most 1 valid payment and reject the extra one |
| **Response Measure** | **0** double charges and **0** negative balances across **100** concurrent/duplicate payment requests  |
| **Priority** | **Must** |

## 

| QA2 | Performance: Throughput |
| :---- | :---- |
| **Source/Actor** | **Multiple customers and agents** |
| **Stimulus/Action** | Submit bill payment requests continuously |
| **Artifact** | PayLink backend API and mock billers |
| **Environment** | Local Docker Compose setup running for **60** seconds |
| **Response** | System processes bill inquiries, holds, biller calls, and confirmations |
| **Response Measure**  | At least **100** payments per second sustained for **60** seconds (**6,000** payments total) with less than **1%** unexpected errors  |
| **Priority**   | **Could** |

## 

| QA3 | Performance: Latency & Timeout |
| :---- | :---- |
| **Source/Actor** | **Customer** |
| **Stimulus/Action** | Pays a bill to a fast biller or a slow biller that takes **12** seconds |
| **Artifact** | Payment orchestration and Biller Integration adapters |
| **Environment** | Normal load with a **10**\-second (`10,000` ms) biller timeout rule |
| **Response** | Fast billers reply quickly; slow billers over **10** seconds mark the payment `Unknown` while keeping funds held |
| **Response Measure** | **95%** of fast-biller API calls finish in **$\leq 500ms$**, and timeout triggers at **10,000 ms** (10 seconds)  |
| **Priority** | **Must** |

# 

| QA4 | Resilience (Biller Outage Isolation) |
| :---- | :---- |
| **Source/Actor** | **Customers paying different billers** |
| **Stimulus/Action** | Send payments while **1** biller is down or timing out |
| **Artifact** | Biller Integration module and payment workers |
| **Environment** | One mock biller offline/slow while other mock billers are healthy |
| **Response** | Payments to the down biller fail or become `Unknown` safely without blocking payments to healthy billers |
| **Response Measure** | **100%** of payments to healthy billers succeed with **0** shared queue/thread lockouts  |
| **Priority** | **Should** |

| QA5 | Modifiability (Adding a Biller / API Change) |
| :---- | :---- |
| **Source/Actor** | **Developer** |
| **Stimulus/Action** | Adds a new biller or updates an existing biller integration (like ElectroCo v2) |
| **Artifact** | Biller Integration module, configuration, and core domain modules |
| **Environment** | Codebase repository and configuration files |
| **Response** | New/updated adapter and config are added while existing core modules stay untouched |
| **Response Measure** | Changes stay in **$\leq 2$** places (Biller Integration \+ config) with **0** code edits needed in Wallet, Fees, or other biller adapters  |
| **Priority** | **Should** |

# 

| QA6 | Auditability (Complete Trail of Money & Admin Actions) |
| :---- | :---- |
| **Source/Actor** | **System, Admin, or Support Employee** |
| **Stimulus/Action** | Executes any money move (top-up, hold, charge, fee, commission, refund) or admin/support change |
| **Artifact** | Ledger, audit log table/service, and action handlers |
| **Environment** | All payment, wallet, and admin/support operations |
| **Response** | System writes an audit record with who did it, when it happened, and why |
| **Response Measure** | **100%** of money moves and admin/support actions have an audit record with **0** missing entries  |
| **Priority** | **Must** |

# 

| QA7 | Testability (Domain Coverage & Hard Cases) |
| :---- | :---- |
| **Source/Actor** | **Developer and GitHub Actions CI** |
| **Stimulus/Action** | Push code or open a pull request |
| **Artifact** | Domain logic classes, unit/integration tests, and **8** hard-case tests |
| **Environment** | Automated CI pipeline run |
| **Response** | Pipeline builds, lints, runs tests, and measures domain code coverage |
| **Response Measure** | At least **70%** line coverage on domain logic and **100%** pass rate on all **8** hard test cases  |
| **Priority** | **Should** |

## **User Stories**

**User Story \#1**

| User Story ID |  FR-01 |
| :---- | :---- |
| **User Story Name**  |  Customer registration  |
| **Actors** |  New Customer |
| **Description** | **As a** new customer**I would like to** register **So that** I can use PayLink with a basic verification level.  |
| **Pre condition** |  The customer does not already have an account.   |
| **Post condition** |  The account exists and has the basic verification level.   |
| **Acceptance Criteria** | **Given** I am not registered, **When** I submit a valid registration, **Then** my account is created and has the basic verification level. |

## 

**User Story \#1.1**

| User Story ID | US-01 |
| :---- | :---- |
| **User Story Name**  | Customer login |
| **Actors** |  Customer (agents, admins and support employees use the same login)  |
| **Description** | **As a** customer**I would like to** log in with my phone number and password**So that** only I can see my wallet and pay bills from it  |
| **Pre condition** | The customer has a registered account   |
| **Post condition** | After a successful login, the customer can access their wallet. After a failed login, no access is given.  |
| **Acceptance Criteria** | **Given** I have a registered account, **When** I enter my correct phone number and password, **Then** I am logged in and can access my wallet **Given** I have a registered account, **When** I enter a wrong password, **Then** I am not logged in and I see an error message **Given** I am not logged in, **When** I try to open my wallet or pay a bill, **Then** the system refuses and asks me to log in  |

**User Story \#2**

| User Story ID | FR-02 |
| :---- | :---- |
| **User Story Name**  |  Upgrade to verified  |
| **Actors** |  Customer (basic level)  |
| **Description** | **As a** basic-level customer**I would like to** be upgraded to verified **So that** my limits are raised.  |
| **Pre condition** | The account exists and is at the basic level.   |
| **Post condition** |  The account is verified and the verified limits apply.  |
| **Acceptance Criteria** | **Given** my account is at the basic level, **When** my upgrade to verified is completed, **Then** my level becomes verified. **Given** my account is verified, **When** I make a transaction, **Then** the verified limits apply instead of the basic limits.  |

**User Story \#3**

| User Story ID | FR-03 |
| :---- | :---- |
| **User Story Name**  |  View balance and transaction history  |
| **Actors** |  Customer |
| **Description** | **As a** customer**I would like to** view my wallet balance (available and held) and my transaction history **So that** I know how much money I can use and what has happened to it.  |
| **Pre condition** |  The customer is registered and logged in  |
| **Post condition** |  |
| **Acceptance Criteria** | **Given** I am logged in, **When** I open my wallet, **Then** I see my available and held balances as separate amounts. **Given** I have past transactions, **When** I open my transaction history, **Then** my transactions are listed. **Given** a payment is in the FundsHeld state, **When** I view my balance, **Then** the held amount appears under held and not under available.  |

**User Story \#4**

| User Story ID | FR-04 |
| :---- | :---- |
| **User Story Name**  |  Top up wallet |
| **Actors** |  Customer |
| **Description** | **As a** customer**I would like to** top up my wallet by simulated card or agent cash **So that** I have funds to pay bills.  |
| **Pre condition** |  The customer is registered and logged in |
| **Post condition** | If the top-up succeeds, the available balance increases by the top-up amount. If it fails, the balance is unchanged  |
| **Acceptance Criteria** | **Given** I choose a simulated card top-up, **When** it succeeds, **Then** my available balance increases by the top-up amount. **Given** I choose agent cash, **When** it succeeds, **Then** my available balance increases by the top-up amount. **Given** a top-up does not succeed, **When** I check my balance, **Then** it is unchanged.  |

**User Story \#5**

| User Story ID | FR-05 |
| :---- | :---- |
| **User Story Name**  | Ledger-based balances  |
| **Actors** | Customer (stakeholder to be confirmed, see Q7)  |
| **Description** | **As a** customer**I would like to**  have every balance change recorded as a ledger entry, with my balance computed from the ledger**So that** my balance is accurate and traceable.  |
| **Pre condition** |  A balance change occurs.  |
| **Post condition** | A ledger entry exists for that change, and the displayed balance equals the amount computed from the ledger.  |
| **Acceptance Criteria** | **Given** any change to my balance occurs, **When** it is applied, **Then** a ledger entry is created for it. **Given** my ledger entries exist, **When** my balance is displayed, **Then** it equals the amount computed from those entries. **Given** a balance change has no ledger entry, **When** the system computes my balance, **Then** that change is not reflected, so no balance change exists without an entry.  |

**User Story \#6**

| User Story ID | FR-06 |
| :---- | :---- |
| **User Story Name**  | Manage billers and services  |
| **Actors** |  Admin  |
| **Description** | **As an** admin**I would like to** add, edit and disable billers and services**So that** the list of billers stays current.  |
| **Pre condition** | The user is an admin. For edit and disable, the biller or service already exists.  |
| **Post condition** | The biller or service is saved, updated, or marked disabled.  |
| **Acceptance Criteria** | **Given** I am an admin, **When** I add a biller or service with its details, **Then** it is saved and available in the system. **Given** an existing biller or service, **When** I edit its details and save, **Then** the changes are stored. **Given** an active biller or service, **When** I disable it, **Then** it is marked disabled.  |

**User Story \#7**

| User Story ID | FR-07 |
| :---- | :---- |
| **User Story Name**  | View billers and required fields  |
| **Actors** |  Customer |
| **Description** | **As a** customer**I would like to** see the list of billers and the input fields each one requires **So that** I know what information to provide to pay a bill.  |
| **Pre condition** | The customer is logged in. At least one biller exists.   |
| **Post condition** |  |
| **Acceptance Criteria** | **Given** I am logged in, **When** I open the biller list, **Then** I see the available billers. **Given** I select a biller, **When** its details open, **Then** I see the input fields it requires. **Given** an admin has disabled a biller, **When** I view the list, **Then** that biller is not offered for selection.	 |

**User Story \#8**

| User Story ID | FR-08 |
| :---- | :---- |
| **User Story Name**  |  Bill inquiry fee breakdown  |
| **Actors** |  Customer  |
| **Description** | **As a** customer**I would like to** view the principal bill amount, applicable Service fee, and total overall charge prior to payment**So that** I am fully aware of the precise cost before finalizing transaction authorization.  |
| **Pre condition** | The customer maintains an active Wallet and supplies valid Biller reference details.  |
| **Post condition** | Bill inquiry summary is displayed; zero funds are placed on Hold or deducted from the Wallet.  |
| **Acceptance Criteria** | **Given** a Biller returns an outstanding balance of 200.00 EGP, **When** a Bill inquiry is performed, **Then** the system displays the 200.00 EGP balance, a 2.50 EGP Service fee, and a total charge of 202.50 EGP. **Given** a bill amount outside single-payment parameters, **When** validated against single-payment limits, **Then** the request is rejected with a clear out-of-bounds error message. **Given** invalid account credentials, **When** the Biller returns an account lookup failure, **Then** the system presents an error message without persisting payment records. |

**User Story \#9**

| User Story ID | FR-09 |
| :---- | :---- |
| **User Story Name**  |  Wallet payment with hold and release  |
| **Actors** |  Customer  |
| **Description** | **As a** customer**I would like to** have funds held prior to Biller settlement and released upon transaction failure**So that** my Wallet balance remains fully protected throughout processing.  |
| **Pre condition** | The customer is authenticated and submits a bill payment within single-payment limits.  |
| **Post condition** | Confirmed payments transition to Completed; failed attempts transition to Failed then Refunded; insufficient balances result in Rejected.  |
| **Acceptance Criteria** | **Given** sufficient Wallet balance and Biller confirmation, **When** a payment is processed, **Then** the transaction progresses through Initiated, FundsHeld, SentToBiller, and Completed with the final charge recorded on the Ledger. **Given** funds are placed in FundsHeld, **When** the Biller rejects or fails the request, **Then** the state updates to Failed then Refunded, releasing the active Hold. **Given** concurrent payment attempts exceeding available balance, **When** processed simultaneously, **Then** the initial request places funds on Hold while the secondary request transitions from Initiated to Rejected. |

**User Story \#10**

| User Story ID | FR-10 |
| :---- | :---- |
| **User Story Name**  |  Idempotent payment processing  |
| **Actors** |  Customer  |
| **Description** | **As a** customer**I would like to** receive the original result when submitting duplicate requests with the same Idempotency key**So that** I am never subjected to duplicate charges.  |
| **Pre condition** | A payment request is submitted incorporating an Idempotency key.  |
| **Post condition** | The original transaction outcome is returned without placing new Holds or invoking the Biller again.  |
| **Acceptance Criteria** | **Given** a payment has reached Completed for a specific Idempotency key, **When** a duplicate request with the identical key arrives, **Then** the stored Completed response is returned without creating new Holds. **Given** an existing request remains in the Unknown state, **When** a duplicate Idempotency key is submitted, **Then** the Unknown status is returned along with notification that processing is ongoing. **Given** an Idempotency key has already been processed, **When** a duplicate key is supplied with conflicting parameters, **Then** the system rejects the request with a conflict error message. |

**User Story \#11**

| User Story ID | FR-11 |
| :---- | :---- |
| **User Story Name**  |  Payment lifecycle state enforcement  |
| **Actors** |  Admin  |
| **Description** | **As an** admin**I would like to** ensure payments undergo valid state transitions strictly matching the defined lifecycle**So that** financial records and Ledger integrity remain consistent.  |
| **Pre condition** | A payment exists in one of the approved system states.  |
| **Post condition** | Permitted transitions are logged with audit details; invalid transitions are rejected and flagged.  |
| **Acceptance Criteria** | **Given** a payment is currently in Initiated, **When** an unapproved transition directly to Completed is attempted, **Then** the system blocks the request and writes a state-violation log. **Given** a SentToBiller payment experiences failure, **When** the failure is processed, **Then** it transitions through Failed then Refunded while preventing any move from Completed to Failed. **Given** a payment has reached Rejected or Refunded, **When** a further state change is requested, **Then** the system denies the update and preserves the terminal state. |

**User Story \#12**

| User Story ID | FR-13 |
| :---- | :---- |
| **User Story Name**  |  Biller timeout handling and re-query  |
| **Actors** |  Customer  |
| **Description** | **As a** customer**I would like to** have timed-out payments marked Unknown and re-queried automatically**So that** the transaction outcome is safely reconciled without risk to my funds.  |
| **Pre condition** | A payment is in SentToBiller with active Wallet Holds.  |
| **Post condition** | Timed-out payments transition to Unknown; scheduled re-queries resolve the outcome or leave funds held pending reconciliation.  |
| **Acceptance Criteria** | **Given** a Biller call exceeds the 10-second timeout, **When** the timeout threshold is reached, **Then** the state updates to Unknown, a processing notice is presented, and re-queries are scheduled for 1, 5, and 15 minutes. **Given** a payment in the Unknown state, **When** a scheduled re-query receives confirmation, **Then** the status updates to Completed, the final charge is committed, and subsequent re-queries are canceled. **Given** an Unknown payment where all 3 automated re-queries fail, **When** the final re-query attempt completes, **Then** the transaction remains Unknown with funds held awaiting manual reconciliation. |

**User Story \#13**

| User Story ID | FR-14 |
| :---- | :---- |
| **User Story Name**  |  TopUpNet callback processing and deduplication  |
| **Actors** |  Admin  |
| **Description** | **As an** admin**I would like to** process incoming TopUpNet callbacks while deduplicating repeated notices**So that** asynchronous payment updates complete accurately without duplicate charges.  |
| **Pre condition** | A TopUpNet transaction exists in SentToBiller or Unknown and a valid callback is received.  |
| **Post condition** | The initial callback updates state and Ledger records; subsequent duplicate callbacks return success without duplicate processing.  |
| **Acceptance Criteria** | **Given** a TopUpNet transaction in Unknown, **When** a successful callback is received, **Then** the status updates to Completed, funds are debited on the Ledger, and HTTP 200 is returned. **Given** a callback has already been processed, **When** a duplicate callback is received, **Then** the system ignores the event without modifying the Ledger and returns HTTP 200\. **Given** a transaction in SentToBiller, **When** a failed callback arrives, **Then** the status updates to Failed then Refunded, releasing the active Hold. |

**User Story \#15**

| User Story ID | FR-15.1 |
| :---- | :---- |
| **User Story Name**  | ElectroCo Bill Inquiry and Immediate Payment  |
| **Actors** | Customer, Agent  |
| **Description** | **As a** customer or agent **I want to** perform a bill inquiry and pay an ElectroCo electricity bill using a meter number **so that** the bill is settled immediately.  |
| **Pre condition** | The actor has an active account with sufficient Wallet balance (bill amount \+ Service fee).    |
| **Post condition** | Hold converts to a final charge on the Ledger; payment status is confirmed.  |
| **Acceptance Criteria** | **Given** an active actor with sufficient Wallet balance and a valid ElectroCo meter number, **When** the actor submits a Bill inquiry and initiates payment, **Then** the system places a Hold on the Wallet for the bill amount plus Service fee before calling ElectroCo, converts the Hold into a final charge on the Ledger upon immediate confirmation, and marks the payment confirmed. **Given** a Hold has been placed on the Wallet for an ElectroCo payment, **When** ElectroCo rejects or fails the payment, **Then** the system releases the Hold and issues a Refund to the Wallet.  |

**User Story \#16**

| User Story ID | FR-15.2 |
| :---- | :---- |
| **User Story Name**  | AquaCo Bill Inquiry and Exact-Amount Payment  |
| **Actors** | Customer, Agent  |
| **Description** | **As a** customer or agent **I want to** perform a bill inquiry and pay an AquaCo water bill using a meter number and account number, ensuring the payment does not exceed the billed amount  **so that** the bill is settled accurately.  |
| **Pre condition** | The actor has an active account with sufficient Wallet balance ,valid meter number and account number are provided.   |
| **Post condition** | Hold converts to a final charge on confirmation, or Hold is released and Refunded on failure.  |
| **Acceptance Criteria** | **Given** an active actor with sufficient Wallet balance and a valid AquaCo meter number and account number, **When** the actor submits a Bill inquiry and pays an amount less than or equal to the billed amount, **Then** the system places a Hold on the Wallet before calling AquaCo and converts the Hold into a final charge on the Ledger upon confirmation. **Given** an AquaCo bill inquiry or payment attempt, **When** the payment amount exceeds the billed amount or AquaCo returns an error, **Then** the payment is rejected and any active Hold is released and Refunded to the Wallet.  |

**User Story \#17**

| User Story ID | FR-15.3 |
| :---- | :---- |
| **User Story Name**  | TopUpNet Asynchronous Mobile Top-Up  |
| **Actors** | Customer, Agent  |
| **Description** | **As a** customer or agent **I want to** submit a TopUpNet mobile top-up using a phone number and have the payment finalized asynchronously. **so that** my mobile balance is recharged reliably.  |
| **Pre condition** | The actor has an active account with sufficient Wallet balance and valid phone number is provided.   |
| **Post condition** | Funds remain on Hold while pending; finalized on "success" callback or released/Refunded on "failed" callback.  |
| **Acceptance Criteria** | **Given** an active actor with sufficient Wallet balance and a valid phone number, **When** the actor submits a TopUpNet top-up and TopUpNet replies "accepted", **Then** the system places a Hold on the Wallet (top-up amount \+ Service fee) before calling TopUpNet and keeps the payment in a pending state with the Hold active. **Given** a pending TopUpNet payment with an active Wallet Hold, **When** TopUpNet invokes the callback URL with "success", **Then** the Hold converts to a final charge on the Ledger and the payment completes. **Given** a pending TopUpNet payment with an active Wallet Hold, **When** TopUpNet invokes the callback URL with "failed", **Then** the Hold is released and the funds are Refunded to the Wallet. |

**User Story \#18**

| User Story ID | FR-16.1 |
| :---- | :---- |
| **User Story Name**  | Standard Service Fee Calculation by Biller Category  |
| **Actors** | Customer, Agent  |
| **Description** | **As a** customer or agent **I want** the applicable Service fee calculated and displayed according to the biller category **so that** I know the exact total charge before confirming payment.  |
| **Pre condition** | A valid bill/top-up amount and Biller are selected; no active promotion applies to the selected Biller.    |
| **Post condition** | Calculated Service fee is included in the total Hold and Ledger entry.  |
| **Acceptance Criteria** | **Given** a payment to ElectroCo or AquaCo outside a promotion period, **When** the Service fee is calculated from configuration, **Then** a fixed Service fee of 2.50 EGP is applied. **Given** a payment to TopUpNet outside a promotion period, **When** the Service fee is calculated from configuration, **Then** the fee is 1.5% of the top-up amount, with a minimum of 1 EGP.  |

**User Story \#19**

| User Story ID | FR-16.2 |
| :---- | :---- |
| **User Story Name**  | Configurable Promotion Period Fee Waiver  |
| **Actors** | Admin, Customer, Agent  |
| **Description** | **As** an admin**,  I want to** configure a promotion period with a start date, end date, and one eligible biller **so that** customers and agents are charged 0 EGP Service fee for that biller during the promotion.  |
| **Pre condition** | Admin has access to system configuration.   |
| **Post condition** | Promotion configuration is saved; payments to the chosen Biller within the active window incur a 0 EGP Service fee.  |
| **Acceptance Criteria** | **Given** an admin has configured one chosen Biller with a promotion start date and end date**, When** a customer or agent submits a payment for that chosen Biller within the configured date range**, Then** the Service fee is 0 EGP. **Given** an active or expired promotion configuration**, When** a payment is submitted for a non-selected Biller or outside the configured start and end dates**, Then** the standard Service fee rules apply**.**  |

**User Story \#20**

| User Story ID | FR-17 |
| :---- | :---- |
| **User Story Name**  | Agent Bill Payment and Commission Earning  |
| **Actors** | Agent  |
| **Description** | **As** an agent**, I want to** pay a bill or top-up on behalf of a customer using my own Wallet and earn a commission upon completion  **so that** I am compensated for facilitating customer payments.  |
| **Pre condition** | The agent has an active account with sufficient Wallet balance to cover the bill amount plus Service fee.   |
| **Post condition** | Agent's Wallet is charged; 40% of the Service fee is credited to the agent's Wallet and recorded on the Ledger upon payment completion.  |
| **Acceptance Criteria** | **Given** an agent submits a payment on behalf of a customer using the agent's own Wallet, **When** the payment status reaches completed , **Then** the agent's Wallet is charged the bill amount plus Service fee, and a Commission equal to 40% of the Service fee is credited to the agent's Wallet and recorded on the Ledger. **Given** an agent has submitted a payment that is still pending or has failed/Refunded**, When** the system evaluates Commission eligibility**, Then** no Commission is credited at submission, at Biller settlement, or upon failure. |

**User Story \#21**

| User Story ID | FR-18.1 |
| :---- | :---- |
| **User Story Name**  | Single-Payment Minimum and Maximum Limit Enforcement  |
| **Actors** | Customer, Agent  |
| **Description** | **As** a customer or agent**, I want** payments outside the allowed single-payment range to be rejected with a clear reason  **so that** invalid transaction amounts are prevented.  |
| **Pre condition** | The actor submits a payment request with a specified bill/top-up amount.   |
| **Post condition** | Out-of-bounds requests are rejected without placing a Hold on the Wallet.  |
| **Acceptance Criteria** | **Given** a customer or agent submits a payment request, **When** the base payment amount (excluding Service fee) is less than 5 EGP, **Then** the system rejects the payment with a clear reason stating the minimum single-payment limit and places no Hold on the Wallet. **Given** a customer or agent submits a payment request, **When** the base payment amount (excluding Service fee) is greater than 10,000 EGP**, Then** the system rejects the payment with a clear reason stating the maximum single-payment limit and places no Hold on the Wallet.  |

**User Story \#22**

| User Story ID | FR-18.2 |
| :---- | :---- |
| **User Story Name**  | Daily Cumulative Limit Enforcement by Account Tier  |
| **Actors** | Customer, Agent  |
| **Description** | **As** a customer or agent**,  I want** my daily cumulative payment volume enforced according to my account verification tier and reset at midnight  **so that** my daily spending remains within permitted thresholds.  |
| **Pre condition** | The actor has an active account (basic or verified tier) and submits a payment request.   |
| **Post condition** | Payments exceeding the remaining daily limit are rejected with a clear reason; daily usage resets at 00:00.  |
| **Acceptance Criteria** | **Given** a basic-tier customer or agent account with a 5,000 EGP daily limit (excluding Service fees), **When** a new payment causes the account's cumulative daily total to exceed 5,000 EGP, **Then** the system rejects the payment with a clear reason. **Given** a verified-tier customer or agent account with a 30,000 EGP daily limit (excluding Service fees), **When** a new payment causes the account's cumulative daily total to exceed 30,000 EGP, **Then** the system rejects the payment with a clear reason. **Given** an account with accumulated daily payment usage, **When** the system clock reaches midnight (00:00), **Then** the cumulative daily payment total resets to 0 EGP.  |

**User Story \#23**

| User Story ID | FR-19 |
| :---- | :---- |
| **User Story Name**  | Velocity-Based Temporary Account Blocking  |
| **Actors** | Customer, Agent  |
| **Description** | **As** a system operator**,  I want an** account that submits more than 5 payment requests within 60 seconds to be automatically blocked for 10 minutes **so that** rapid automated abuse is prevented.  |
| **Pre condition** | Customer or agent account is active.    |
| **Post condition** | The account is blocked for 10 minutes upon the 6th qualifying request within 60 seconds, then automatically unblocks after 10 minutes.  |
| **Acceptance Criteria** | **Given** an active customer or agent account has submitted 5 qualifying payment requests (reaching fraud checks, including rejected requests, excluding idempotent replays) within 60 seconds, **When** a 6th qualifying payment request reaches fraud checks within that same 60-second window, **Then** the system blocks the account for 10 minutes and rejects further payment attempts with a clear reason. **Given** an account submits a payment request with a previously processed Idempotency key,  **When** the request is evaluated by the system**, Then** it is not counted toward the 60-second velocity limit**. Given** an account was automatically blocked due to velocity rules**, When** 10 minutes have elapsed since the block was applied**, Then** the system automatically unblocks the account without manual intervention.  |

**User Story \#24**

| User Story ID | FR-20 |
| :---- | :---- |
| **User Story Name**  | Search Payment by Reference and View Full History  |
| **Actors** | Support Employee  |
| **Description** | **As** a support employee**,  I want to** search for a payment by its reference and view its complete lifecycle history  **so that** I can investigate and resolve customer or agent inquiries.  |
| **Pre condition** | The support employee is authenticated; payment reference exists in the system.  |
| **Post condition** | Full payment record and audit trail are displayed to the support employee.  |
| **Acceptance Criteria** | **Given** an authenticated support employee and an existing payment reference**, When** the support employee searches by that payment reference**, Then** the system displays the reference, Idempotency key, customer and agent identifiers, Biller, amount, Service fee, Commission, all status transitions with timestamps and reasons, all Ledger entries, Biller response summary, and notification outcome. **Given** an authenticated support employee**, When** the support employee searches for a non-existent payment reference, **Then** the system displays a clear not-found message. |

**User Story \#25**

| User Story ID | FR-21 |
| :---- | :---- |
| **User Story Name**  | Support Employee Block and Unblock Account  |
| **Actors** | Support Employee  |
| **Description** | **As** a support employee**,  I want to** manually block and unblock customer or agent accounts.  **so that** I can intervene on suspicious or resolved account issues.  |
| **Pre condition** | The support employee is authenticated; the target account belongs to a customer or agent.  |
| **Post condition** | Target account status is updated to blocked or active; new payments are prevented while blocked.  |
| **Acceptance Criteria** | **Given** an authenticated support employee and an active customer or agent account,  **When** the support employee blocks the account, **Then** the account status changes to blocked and any subsequent payment attempts from that account are rejected with a clear reason. **Given** an authenticated support employee and a blocked customer or agent account, **When** the support employee unblocks the account, **Then** the account status returns to active and the account can initiate payments again. **Given** an authenticated support employee and an admin account, **When** the support employee attempts to block or unblock the admin account,**Then** the system denies the action. |

**User Story \#26**

| User Story ID | FR-22 |
| :---- | :---- |
| **User Story Name**  | Completion and failure notifications |
| **Actors** | Customer |
| **Description** | **As a** Customer **I would like to** receive an SMS and a push notification whenever my bill payment completes or fails **So that** I immediately know the outcome of my payment and the clear reason if it failed |
| **Pre condition** | A bill payment has been initiated by the customer and transitions to either Completed or Failed (and hold released if failed), with valid customer contact details and message templates configured.  |
| **Post condition** | Both an SMS and a push notification containing the payment reference, amount, and status/failure reason are sent to the customer, and delivery status is logged.  |
| **Acceptance Criteria** | Given a customer's payment of 352.50 EGP to ElectroCo is confirmed by the biller and transitions to Completed When the payment completion event is triggered Then the system sends both an SMS and a push notification to the customer with the payment reference, amount, and confirmation statusThe System logs this transaction. |

**User Story \#27**

| User Story ID | FR-23 |
| :---- | :---- |
| **User Story Name**  | Notification retry and undelivered status |
| **Actors** | Notifications System |
| **Description** | **As a** System / Operations Team **I would like to** automatically retry failed SMS or email notifications up to 3 times before marking them as undelivered **So** **that** temporary provider glitches do not lose customer receipts |
| **Pre condition** | A notification has been triggered for a payment event, and the external notification provider is unreachable or returns an error  |
| **Post condition** | If any of the 3 retries succeeds, the notification status is marked Delivered; if all 3 retries fail, the status is marked Undelivered and logged, while payment remains Completed no matter what.  |
| **Acceptance Criteria** | Given a payment has transitioned to Completed and the SMS provider is down When the Notifications module attempts delivery and fails the initial send plus 3 automated retries Then the notification is marked Undelivered in the notification log, and the payment itself remains in the Completed state |

**User Story \#28**

| User Story ID | FR-24 |
| :---- | :---- |
| **User Story Name**  | Dynamic configuration of fees and limits |
| **Actors** | Admin |
| **Description** | **As an** Admin **I would like to** update service fee rules and transaction daily limits without redeploying the application **So that** PayLink can quickly adjust pricing and limits in production without downtime |
| **Pre condition** | The admin is authenticated with administrative privileges.  |
| **Post condition** | The updated fee or limit are persisted, recorded in the audit log, and immediately enforced for the next payments  |
| **Acceptance Criteria** | Given I am an authenticated Admin and the current electricity service fee is X EGP When I update the electricity service fee to Y EGP and save the configuration Then the new fee rule takes effect immediately on the next bill inquiry and payment without redeploying the backend, and the change is written to the audit log  |

**User Story \#29**

| User Story ID | FR-25 |
| :---- | :---- |
| **User Story Name**  | Audit logging for money movements and admin actions |
| **Actors** | Admin \- Auditor \- System |
| **Description** | **As an** Auditor / Admin / Backend **I would like to** every money movement and administrative action to be written to an immutable audit log with who and when **So that** PayLink maintains 100% traceability and regulatory accountability across all wallet and system operations |
| **Pre condition** | Any wallet ledger movement or privileged action is executed.  |
| **Post condition** | An append-only audit record is persisted containing the actor ID/role, timestamp, action type, amount, and reason.  |
| **Acceptance Criteria** | Given a customer completes a X EGP bill payment When the ledger entries for the hold release, charge, and fee income are committed Then corresponding audit log entries are recorded capturing the customer ID, exact timestamp, action type (administrative action or normal transaction), amount and reason |

**User Story \#30**

| User Story ID | FR-26 |
| :---- | :---- |
| **User Story Name**  | Daily report from settlement file |
| **Actors** | Support Employee / Finance Admin |
| **Description** | **As a** Finance Admin / Support Employee **I would like to** the system to compare PayLink's payment records against each biller's daily settlement file and produce a difference report **So that** mismatches (such as a payment PayLink marked Failed or Unknown that the biller actually received) are flagged for resolution |
| **Pre condition** | A biller's daily settlement file listing confirmed payments is available/uploaded for a given settlement date, and PayLink has recorded payments for that same date.  |
| **Post condition** | A daily reconciliation report is generated summarizing matched payments and listing every discrepancy (missing on biller side, missing on PayLink side, status mismatch, or amount mismatch) for support review.  |
| **Acceptance Criteria** | Given ElectroCo's nightly settlement file lists payment REF-1001 as paid, while PayLink's database has REF-1001 recorded as Failed When the nightly reconciliation job processes the settlement file Then the system generates a daily reconciliation report that flags REF-1001 as a status mismatch discrepancy for support review |

**User Story \#31**

| User Story ID | FR-27 |
| :---- | :---- |
| **User Story Name**  | Customer refund request |
| **Actors** | Customer, Support Employee |
| **Description** | **As a** Customer **I would like to** request a refund on a completed bill payment then a Support Employee can review and approve it **So that** erroneous or disputed completed charges can be formally investigated and credited back to my wallet |
| **Pre condition** | The customer has an existing payment in the Completed state.  |
| **Post condition** | Upon support approval, the payment is marked Refunded, compensating ledger entries credit the customer's available wallet balance, and an audit log entry is recorded.  |
| **Acceptance Criteria** | Given a customer has a Completed payment and submits a refund request with a reason When a Support Employee reviews and approves the refund request Then the payment status updates to Refunded, the payment amount refunded back to the customer's available balance, and an audit entry logs the approval |

**User Story \#32**

| User Story ID | FR-28 |
| :---- | :---- |
| **User Story Name**  | Admin daily financial report |
| **Actors** | Admin |
| **Description** | **As an** Admin **I would like to** view daily aggregated totals for payments, fees earned, commissions paid, and failure counts per biller **So that** I can monitor daily revenue, agent payouts, and biller reliability at a glance |
| **Pre condition** | The admin is authenticated  |
| **Post condition** | The system returns accurate daily summary figures calculated from ledger and payment records.  |
| **Acceptance Criteria** | Given I am an authenticated Admin and payments, fees, agent commissions, and biller failures occurred on 2026-11-22 When I request the daily summary report for 2026-11-22 Then the system displays total payment count, total service fees earned, total agent commissions paid, and total failed payments grouped by each biller  |

##  **Questions and Decisions**

| Question |  Decision	 | Why |
| ----- | ----- | ----- |
| How do users log in? The brief starts the payment flow with "Login" (section 2.2), but no FR covers it.  | Users log in with phone number and password. Customers, agents, admins and support employees all use the same login.  | The brief doesn't specify a mechanism, and the UI isn't graded. Phone and password is the simplest choice and matches the registration details in FR-1.  |
| What is needed to register (FR-1)? What does "basic" mean? | Name, phone number and password. A new account is "basic" and can pay up to 5,000 EGP per day.  | The brief only defines basic by its lower limit (section 2.6). Keeping registration small keeps it simple.  |
| Who upgrades a customer to verified (FR-2)?  | An admin does it manually after a simulated document check. Verified accounts can pay up to 30,000 EGP per day.  | The brief doesn't say who upgrades. An admin action is the easiest to build and test.  |
| What does the transaction history show (FR-3)?  | All top-ups, payments and refunds, in every payment state (including Unknown and Rejected), newest first.  | The customer should see a payment that is "being processed" (hard case 2).  |
| What happens if a top-up fails (FR-4)? Who confirms agent cash?  | A failed top-up leaves the balance unchanged. For agent cash, the agent enters the customer and amount, and the wallet is credited right away.  | The brief doesn't say. Money is only recorded when the top-up succeeds.  |
| What happens to payments in progress when a biller is disabled (FR-6)? Are disabled billers shown (FR-7)?  | Disabling only blocks new payments. Payments already in progress finish normally. Disabled billers are hidden from the customer's list.  | The brief says nothing about this. This is the safest choice, because it never leaves a customer's money stuck.  |
| Input identifiers for billers (FR-15) ? | ElectroCo: meter number. AquaCo: meter number \+ account number. TopUpNet: phone number. NetCo: line ID.  | Each biller needs different input fields, and the Biller Catalog stores them as required fields per biller (FR-7).  |
| Hold vs. immediate debit for TopUpNet and NetCo? | Funds are always held before the biller is called. On confirmation the hold becomes a final charge. On failure the hold is released and the payment is Refunded.  | Stated in the brief for every biller (section 2.2 and the life cycle in 2.5). It protects the customer's balance while the result is pending.  |
| Is NetCo in scope?  | No, NetCo is in scope.  | It’s optional  |
| Service fee rules (FR-16) ? | Electricity and water: fixed 2.50 EGP. Mobile top-up: 1.5% of the amount, minimum 1 EGP. Paid by the customer  | Taken from section 2.6 of the brief. All values live in configuration, so they can change without redeploying (FR-24).  |
| Promotion period ? | The fee is 0 for one chosen biller between a configurable start and end date. Admins decide the dates, and all values live in configuration.  | Matches section 2.6. Admin control fits FR-24 and the audit rule (FR-25).  |
| Commission (FR-17)  | 40% of the service fee, credited to the agent's wallet when the payment reaches Completed, not at submission and not at biller settlement.  | Stated in section 2.6. Crediting only on completion avoids paying commission on payments that fail.  |
| Whose wallet pays for an agent payment ? | The agent's wallet.  | The costumer pay the agent in cash and the agent’s wallet pays PayLink |
| Limits for (FR-18)?  | Daily limit: 5,000 EGP (basic), 30,000 EGP (verified). Single payment: minimum 5 EGP, maximum 10,000 EGP. The service fee is not counted.  | Numbers come from section 2.6. Excluding the fee keeps the single-payment limit simple, so a 10,000 EGP bill is still allowed.  |
| Do limits differ by actor?  | No. They are the same for customers and agents.  | Limits follow the verification level only, as the brief describes  |
| Daily reset at midnight or after 24 hours? | The daily limit resets at midnight.  | A calendar-day reset is easy to explain and to test with a fixed clock.  |
| What counts for the velocity rule (FR-19) ? | Every payment request that reaches the fraud checks counts, including ones that are later rejected, but not idempotent replays. More than 5 in 60 seconds blocks the account for 10 minutes.  | It catches spamming of rejected requests, and a replay with the same idempotency key is not a new payment (FR-10).  |
| Does blocking end automatically after the 10-minute block ? | Yes, the account unblocks automatically.  | The brief says "blocked for 10 minutes", which implies it expires on its own.  |
| What are the fields in a payment's "full history" (FR-20) ? | Reference, idempotency key, customer and agent, biller, amount, fee, commission, status transitions with timestamps and reasons, ledger entries, biller response summary, notification outcome.  | Gives support enough to investigate a dispute without storing raw biller data. It links to the ledger (FR-5) and the audit log (FR-25).  |
| Which accounts can support  block (FR-21) ? | Customer and agent accounts only.  | Prevents support from blocking admins, which avoids privilege abuse. |

## 