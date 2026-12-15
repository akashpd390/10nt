/**
 * @file create-user.ts
 * @module db/create-user
 * @description Backend CLI utility to create an isolated landlord account in the shared database.
 * Usage: npm run user:create -- <email> <password>
 */

import * as path from 'path';
import * as dotenv from 'dotenv';

// Load root .env first, then backend/.env if present
dotenv.config({ path: path.resolve(__dirname, '../../../.env') });
dotenv.config({ path: path.resolve(__dirname, '../../.env') });

import { db } from './index';
import { users } from './schema';
import { hashPassword } from '../modules/auth/auth.service';
import { eq } from 'drizzle-orm';

async function createUser() {
  const [, , emailArg, passwordArg] = process.argv;

  if (!emailArg || !passwordArg) {
    console.error('❌ Usage: npm run user:create -- <email> <password>');
    process.exit(1);
  }

  const email = emailArg.trim().toLowerCase();
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    console.error('❌ Invalid email format.');
    process.exit(1);
  }

  if (passwordArg.length < 8) {
    console.error('❌ Password must be at least 8 characters long.');
    process.exit(1);
  }

  const [existing] = await db.select().from(users).where(eq(users.email, email)).limit(1);
  if (existing) {
    console.error(`❌ A landlord account already exists for ${email}`);
    process.exit(1);
  }

  const passwordHash = await hashPassword(passwordArg);
  const [created] = await db
    .insert(users)
    .values({
      email,
      passwordHash,
    })
    .returning({ id: users.id, email: users.email, createdAt: users.createdAt });

  console.log(`✅ Created isolated landlord account: ${created.email} (id: ${created.id})`);
  process.exit(0);
}

createUser().catch((err) => {
  console.error('❌ Failed to create user:', err);
  process.exit(1);
});
