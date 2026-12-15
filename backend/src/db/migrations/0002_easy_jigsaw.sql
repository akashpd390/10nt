ALTER TABLE "bills" ADD COLUMN "bill_no" integer DEFAULT 1 NOT NULL;--> statement-breakpoint
ALTER TABLE "bills" ADD COLUMN "prev_reading_date" timestamp with time zone;--> statement-breakpoint
ALTER TABLE "bills" ADD COLUMN "curr_reading_date" timestamp with time zone;--> statement-breakpoint
ALTER TABLE "bills" ADD COLUMN "previous_balance" numeric(12, 2) DEFAULT '0.00' NOT NULL;--> statement-breakpoint
ALTER TABLE "bills" ADD COLUMN "last_payment_amount" numeric(12, 2);--> statement-breakpoint
ALTER TABLE "bills" ADD COLUMN "last_payment_date" timestamp with time zone;