import { spawn } from 'node:child_process';
import { existsSync } from 'node:fs';
import { createInterface } from 'node:readline';

const envFile = new URL('../.env', import.meta.url);
if (existsSync(envFile)) process.loadEnvFile(envFile);

const bankAccount = (process.env.BANK_ACOUNT_ID?.trim() || process.env.BANK_ACCOUNT_ID?.trim());
if (!bankAccount || !/^[A-Za-z0-9_-]+$/.test(bankAccount)) {
  console.error('Đặt BANK_ACOUNT_ID bằng XID của tài khoản SePay Sandbox trong .env.');
  process.exitCode = 1;
} else {
  await simulatePayments();
}

async function simulatePayments() {
  const terminal = createInterface({ input: process.stdin, output: process.stdout });
  let amount;
  let closed = false;
  terminal.once('close', () => { closed = true; });
  const askAmount = 'Số tiền VND (Enter hoặc q để thoát): ';
  terminal.setPrompt(askAmount);
  terminal.prompt();

  try {
    for await (const line of terminal) {
      const value = line.trim();
      if (!value || value.toLowerCase() === 'q') break;
      if (!amount) {
        if (!/^\d+$/.test(value) || Number(value) < 1000 || Number(value) > 499000000) {
          console.error('Nhập số nguyên từ 1.000 đến 499.000.000 VND.');
        } else {
          amount = String(Number(value));
          terminal.setPrompt('Mã thanh toán (paymentCode): ');
        }
      } else if (!/^[A-Za-z0-9]{1,64}$/.test(value)) {
        console.error('Nhập mã thanh toán chỉ gồm chữ và số.');
      } else {
        const status = await simulate(amount, value);
        if (status !== 0) {
          console.error(`SePay CLI kết thúc với mã ${status}. Kiểm tra giao dịch Sandbox trước khi gửi lại.`);
          process.exitCode = 1;
        }
        amount = undefined;
        terminal.setPrompt(askAmount);
      }
      if (!closed) terminal.prompt();
    }
  } catch (error) {
    console.error(`Không chạy được SePay CLI. Kiểm tra lệnh sepay trong PATH. ${error.message}`);
    process.exitCode = 1;
  } finally {
    terminal.close();
  }
}

function simulate(amount, paymentCode) {
  const args = ['sandbox', 'simulate', 'payment_in', '--env', 'sandbox', '--no-input',
    '--bank-account', bankAccount, '--amount', amount, '--override', `content=${paymentCode}`];
  // Windows npm installs a .cmd shim. Only validated single-token values enter the command string.
  const windows = process.platform === 'win32';
  const command = windows ? 'cmd.exe' : 'sepay';
  const commandArgs = windows ? ['/d', '/s', '/c', ['sepay', ...args].join(' ')] : args;
  return new Promise((resolve, reject) => {
    const child = spawn(command, commandArgs, { stdio: ['ignore', 'inherit', 'inherit'] });
    child.once('error', reject);
    child.once('close', status => resolve(status ?? 1));
  });
}
