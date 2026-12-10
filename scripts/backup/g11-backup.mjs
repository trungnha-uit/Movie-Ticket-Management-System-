import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { createCipheriv, createDecipheriv, createHash, randomBytes, randomUUID } from 'node:crypto';
import { link, mkdir, readFile, readdir, realpath, rmdir, unlink, writeFile } from 'node:fs/promises';
import { isAbsolute, join, relative, resolve, sep } from 'node:path';

const day = 24 * 60 * 60 * 1000;
const maxBuffer = 512 * 1024 * 1024;
const hash = bytes => createHash('sha256').update(bytes).digest('hex');
const date = value => new Date(value);
const utc = value => date(value).toISOString();
const root = process.env.G11_BACKUP_ROOT;
const keyFile = process.env.G11_BACKUP_KEY_FILE;
const operator = process.env.G11_BACKUP_OPERATOR;

function week(value) {
    const local = date(Date.parse(value) + 7 * 60 * 60 * 1000);
    local.setUTCDate(local.getUTCDate() - (local.getUTCDay() + 6) % 7);
    return utc(local).slice(0, 10);
}

function month(value) {
    return utc(Date.parse(value) + 7 * 60 * 60 * 1000).slice(0, 7);
}

function retain(rows, slot, count) {
    const selected = new Map();
    for (const row of rows) {
        const name = slot(row.cutoff);
        if (!selected.has(name)) selected.set(name, row.id);
        if (selected.size === count) break;
    }
    return selected;
}

async function publish(path, bytes) {
    const temporary = path + '.' + randomUUID() + '.partial';
    await writeFile(temporary, bytes, { flag: 'wx', mode: 0o600 });
    try {
        await link(temporary, path);
    } finally {
        await unlink(temporary);
    }
}

function psql(source, command, args, input) {
    const environment = { ...process.env };
    if (process.env.G11_BACKUP_ISOLATED === '1') {
        const name = source === 'source' ? process.env.G11_BACKUP_TEST_SOURCE_DB : process.env.G11_BACKUP_TEST_VERIFY_DB;
        assert.match(name ?? '', source === 'source' ? /^g11_[a-f0-9]{12}_source$/ : /^g11_[a-f0-9]{12}_verify$/);
        assert.ok(!process.env.G11_BACKUP_SOURCE_SERVICE && !process.env.G11_BACKUP_VERIFY_SERVICE);
        return execFileSync('docker', ['exec', '-i', 'movie-ticket-g1-tests', command, '-U', 'g1_tests', '-d', name, ...args], {
            env: environment, input, maxBuffer, windowsHide: true, stdio: ['pipe', 'pipe', 'pipe'],
        });
    }

    const service = source === 'source' ? process.env.G11_BACKUP_SOURCE_SERVICE : process.env.G11_BACKUP_VERIFY_SERVICE;
    assert.match(service ?? '', /^[\w-]+$/, 'Configure each connection as a libpq service');
    assert.notEqual(process.env.G11_BACKUP_SOURCE_SERVICE, process.env.G11_BACKUP_VERIFY_SERVICE);
    return execFileSync(command, ['-d', 'service=' + service, ...args], {
        env: environment, input, maxBuffer, windowsHide: true, stdio: ['pipe', 'pipe', 'pipe'],
    });
}

function sql(source, statement) {
    return psql(source, 'psql', ['-X', '-v', 'ON_ERROR_STOP=1', '-tAc', statement]).toString().trim();
}

function seal(payload, header, key) {
    const iv = randomBytes(12);
    const cipher = createCipheriv('aes-256-gcm', key, iv).setAAD(Buffer.from(JSON.stringify(header)));
    const ciphertext = Buffer.concat([cipher.update(payload), cipher.final()]);
    return Buffer.concat([iv, cipher.getAuthTag(), ciphertext]);
}

function unseal(bytes, header, key) {
    const cipher = createDecipheriv('aes-256-gcm', key, bytes.subarray(0, 12)).setAAD(Buffer.from(JSON.stringify(header)));
    cipher.setAuthTag(bytes.subarray(12, 28));
    return Buffer.concat([cipher.update(bytes.subarray(28)), cipher.final()]);
}

const inventoryQuery = `select coalesce(jsonb_agg(jsonb_build_object('id',id,'uri',object_uri,'sha256',sha256) order by id),'[]')
    from movie_app.archive_packages`;

async function readVerified(dir, key) {
    const rows = [];
    for (const name of await readdir(dir)) {
        if (!/^[-a-f0-9]{36}\.json$/.test(name)) continue;
        const row = JSON.parse(await readFile(join(dir, name), 'utf8'));
        assert.equal(row.header.id + '.json', name);
        assert.equal(row.header.format, 1);
        assert.equal(row.header.keyReference, process.env.G11_BACKUP_KEY_VERSION);
        const bytes = await readFile(join(dir, row.header.id + '.aesgcm'));
        assert.equal(hash(bytes), row.sha256);
        unseal(bytes, row.header, key);
        assert.ok(Date.parse(row.verifiedAt) >= Date.parse(row.header.cutoff));
        rows.push({ ...row.header, verifiedAt: row.verifiedAt });
    }
    return rows.sort((a, b) => Date.parse(b.cutoff) - Date.parse(a.cutoff));
}

async function updateRetention(dir, rows) {
    const weekly = retain(rows, week, 8);
    const monthly = retain(rows, month, 12);
    const keep = new Set([...weekly.values(), ...monthly.values()]);
    const retention = { weekly: Object.fromEntries(weekly), monthly: Object.fromEntries(monthly) };
    await publish(join(dir, 'retention-' + randomUUID() + '.json'), JSON.stringify(retention, null, 2));
    for (const row of rows) {
        if (keep.has(row.id)) continue;
        await unlink(join(dir, row.id + '.json'));
        await unlink(join(dir, row.id + '.aesgcm'));
    }
    return retention;
}

function targetReady() {
    const target = JSON.parse(sql('verify', `select json_build_object('name',current_database(),
        'empty',to_regnamespace('movie_app') is null,
        'loopback',inet_server_addr() is null or inet_server_addr() <<= inet '127.0.0.0/8' or inet_server_addr()=inet '::1')`));
    assert.ok(target.loopback && target.empty && /^g11_.*verify$/.test(target.name),
        'Restore verification requires a new empty isolated g11_*verify database');
}

async function restorePayload(saved) {
    const archiveDirectory = await realpath(process.env.G11_ARCHIVE_ROOT);
    for (const asset of saved.assets) assert.equal(hash(Buffer.from(asset.contents, 'base64')), asset.sha256);
    psql('verify', 'pg_restore', ['--exit-on-error', '--single-transaction', '--no-owner'], Buffer.from(saved.dump, 'base64'));
    const inventory = JSON.parse(sql('verify', inventoryQuery));
    for (const item of inventory) {
        const file = await realpath(join(archiveDirectory, item.id + '.aesgcm'));
        assert.ok(inside(archiveDirectory, file), 'Archive object lies outside its inventory root');
        assert.equal(hash(await readFile(file)), item.sha256, 'Archive object integrity mismatch');
    }
    // Restore enforces all validated constraints; also assert the application relations exist.
    const checkedTables = Number(sql('verify', "select count(*) from pg_class where relnamespace='movie_app'::regnamespace and relkind='r'"));
    assert.ok(checkedTables > 0);
    return { checkedTables, assets: saved.assets.length, archiveObjects: inventory.length };
}

async function snapshot(dir, key) {
    const before = await readVerified(dir, key);
    targetReady();
    const header = {
        id: randomUUID(), format: 1, cutoff: utc(Date.now()), operator,
        keyReference: process.env.G11_BACKUP_KEY_VERSION,
        build: process.env.G11_BACKUP_BUILD,
    };
    // Configuration references and non-DB asset exports are operator-staged.
    // The descriptor is versioned inside the encrypted backup and never holds keys.
    const config = JSON.parse(await readFile(process.env.G11_BACKUP_DEPENDENCIES, 'utf8'));
    assert.ok(Array.isArray(config.requiredKeyVersions) && Array.isArray(config.assetInventory)
        && typeof config.configurationVersion === 'string');
    const assetDirectory = await realpath(process.env.G11_BACKUP_ASSET_ROOT);
    const assets = [];
    for (const item of config.assetInventory) {
        assert.ok(typeof item.path === 'string' && !isAbsolute(item.path));
        const file = await realpath(join(assetDirectory, item.path));
        assert.ok(inside(assetDirectory, file), 'Asset lies outside its inventory root');
        const contents = await readFile(file);
        assert.equal(hash(contents), item.sha256, 'Asset inventory integrity mismatch');
        assets.push({ path: item.path, sha256: item.sha256, contents: contents.toString('base64') });
    }
    const dump = psql('source', 'pg_dump', ['--format=custom', '--no-owner']);
    const body = Buffer.from(JSON.stringify({ dump: dump.toString('base64'), dependencies: config, assets }));
    const bytes = seal(body, header, key);
    const object = join(dir, header.id + '.aesgcm');
    await publish(object, bytes);
    const saved = JSON.parse(unseal(await readFile(object), header, key));
    assert.deepEqual(saved.dependencies, config);
    const verification = await restorePayload(saved);
    const verifiedAt = utc(Date.now());
    const manifest = { header, sha256: hash(bytes), verifiedAt, ...verification };
    await publish(join(dir, header.id + '.json'), JSON.stringify(manifest, null, 2));
    const retention = await updateRetention(dir, [{ ...header, verifiedAt }, ...before]);
    return { status: 'VERIFIED', ...manifest, retention, isolatedRestoreMs: Date.parse(verifiedAt) - Date.parse(header.cutoff) };
}

function inside(directory, path) {
    const part = relative(directory, path);
    return part === '' || (!isAbsolute(part) && part !== '..' && !part.startsWith('..' + sep));
}

async function main() {
    assert.ok(root && keyFile && operator && process.env.G11_BACKUP_KEY_VERSION, 'Configure backup root, operator and recovery key');
    assert.ok(isAbsolute(root) && isAbsolute(keyFile), 'Use absolute storage and key paths');
    await mkdir(root, { recursive: true, mode: 0o700 });
    const backups = await realpath(root);
    const secret = await realpath(keyFile);
    assert.ok(!inside(backups, secret) && !inside(resolve('.'), secret), 'Keep the key outside the repository and backup storage');
    const key = Buffer.from((await readFile(secret, 'utf8')).trim(), 'base64');
    assert.equal(key.length, 32, 'An AES-256 backup key must contain 32 bytes');
    const mode = process.argv[2];
    if (mode === 'audit') {
        const rows = await readVerified(backups, key);
        assert.ok(rows.length && Date.now() - Date.parse(rows[0].cutoff) <= 7 * day, 'No recoverable cutoff within seven days');
        return { status: 'VERIFIED', latest: rows[0], gapMs: Date.now() - Date.parse(rows[0].cutoff) };
    }
    if (mode === 'restore') {
        const id = process.argv[3];
        const rows = await readVerified(backups, key);
        const row = rows.find(candidate => candidate.id === id);
        assert.ok(row, 'Choose an existing verified backup ID');
        targetReady();
        const { verifiedAt, ...header } = row;
        const bytes = await readFile(join(backups, id + '.aesgcm'));
        const saved = JSON.parse(unseal(bytes, header, key));
        const restored = await restorePayload(saved);
        return { status: 'DATABASE_RESTORED', id, cutoff: row.cutoff, applicationStarted: false, ...restored };
    }
    assert.equal(mode, 'snapshot', 'Choose snapshot, audit or restore');
    assert.ok(process.env.G11_BACKUP_BUILD && process.env.G11_BACKUP_DEPENDENCIES && process.env.G11_ARCHIVE_ROOT
        && process.env.G11_BACKUP_ASSET_ROOT,
        'Configure build, dependency inventory and independent archive root');
    const archiveRoot = await realpath(process.env.G11_ARCHIVE_ROOT);
    assert.ok(!inside(backups, archiveRoot) && !inside(archiveRoot, backups), 'Keep archive storage outside backup rotation');
    const lock = join(backups, 'snapshot.lock');
    await mkdir(lock);
    try {
        return await snapshot(backups, key);
    } finally {
        await rmdir(lock);
    }
}

try {
    console.log(JSON.stringify(await main(), null, 2));
} catch (error) {
    // Never emit command lines, SQL output, environment, secrets or package contents.
    console.error(error.code === 'ERR_ASSERTION' ? error.message : 'Backup or recovery command failed (' + (error.code ?? error.name) + ').');
    if (process.env.G11_BACKUP_ISOLATED === '1' && error.stderr) {
        console.error(String(error.stderr).split(/\r?\n/, 1)[0]);
    }
    process.exitCode = 1;
}
