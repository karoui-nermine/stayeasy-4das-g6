'use strict';

const { randomBytes } = require('node:crypto');
const { Pool } = require('pg');
const { hashPassword } = require('../password');

const accounts = [
  {
    email: process.env.DEMO_OWNER_EMAIL || 'proprietaire.demo@stayeasy.local',
    prenom: 'Propriétaire',
    nom: 'Démo',
    role: 'PROPRIETAIRE',
  },
  {
    email: process.env.DEMO_TECHNICIAN_EMAIL || 'technicien.demo@stayeasy.local',
    prenom: 'Technicien',
    nom: 'Démo',
    role: 'EQUIPE_TECHNIQUE',
  },
];

async function createDemoAccounts() {
  if (process.env.CREATE_DEMO_ACCOUNTS !== 'true' || process.env.NODE_ENV === 'production') {
    throw new Error('Activez CREATE_DEMO_ACCOUNTS=true dans un environnement local uniquement.');
  }
  if (new Set(accounts.map(account => account.email.toLowerCase())).size !== accounts.length) {
    throw new Error('Les adresses des comptes de démonstration doivent être différentes.');
  }

  const pool = new Pool({
    connectionString: process.env.DB_URL || 'postgresql://stayeasy:stayeasy@localhost:5432/user_db',
  });
  let client;
  let transactionStarted = false;
  try {
    client = await pool.connect();
    await client.query('BEGIN');
    transactionStarted = true;
    const emails = accounts.map(account => account.email.toLowerCase());
    const existing = await client.query(
      'SELECT email FROM users WHERE lower(email) = ANY($1::text[])',
      [emails],
    );
    if (existing.rowCount) {
      throw new Error(`Un compte existe déjà pour ${existing.rows.map(row => row.email).join(', ')}; aucun compte n'a été modifié.`);
    }

    const credentials = [];
    for (const account of accounts) {
      const password = randomBytes(24).toString('base64url');
      const passwordHash = await hashPassword(password);
      await client.query(
        `INSERT INTO users(keycloak_id,password_hash,nom,prenom,email,telephone,role,statut)
         VALUES(NULL,$1,$2,$3,$4,NULL,$5,'ACTIF')`,
        [passwordHash, account.nom, account.prenom, account.email, account.role],
      );
      credentials.push({ email: account.email, password, role: account.role });
    }

    await client.query('COMMIT');
    transactionStarted = false;
    console.log(JSON.stringify(credentials, null, 2));
  } catch (error) {
    if (client && transactionStarted) await client.query('ROLLBACK');
    throw error;
  } finally {
    if (client) client.release();
    await pool.end();
  }
}

createDemoAccounts().catch(error => {
  console.error(error.message);
  process.exitCode = 1;
});
