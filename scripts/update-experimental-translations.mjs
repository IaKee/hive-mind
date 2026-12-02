import fs from "node:fs";
import path from "node:path";
import process from "node:process";

const root = path.resolve(import.meta.dirname, "..");
const langDir = path.join(root, "src", "main", "resources", "assets", "hivemind", "lang");
const referenceFile = path.join(langDir, "en_us.json");
const googleEndpoint = "https://translate.googleapis.com/translate_a/single";
const dryRun = process.argv.includes("--dry-run");
const englishFallback = process.argv.includes("--english-fallback");
const onlyArgument = process.argv.find((argument) => argument.startsWith("--only="));
const onlyLocales = onlyArgument
  ? new Set(onlyArgument.slice("--only=".length).split(",").filter(Boolean))
  : null;

// Google Translate does not expose every Minecraft locale. These aliases keep
// regional/dialect drafts in the nearest available language; special Minecraft
// novelty locales are handled below without a network request.
const targetOverrides = {
  ast_es: "es",
  bar: "de",
  be_latn: "be",
  brb: "nl",
  cbk_zam: "es",
  de_at: "de",
  de_ch: "de",
  en_au: "en",
  en_ca: "en",
  en_gb: "en",
  en_nz: "en",
  en_pt: "en",
  en_ud: "en",
  enp: "en",
  enws: "en",
  esan: "es",
  fil_ph: "tl",
  fra_de: "de",
  fr_ca: "fr-CA",
  fr_ch: "fr",
  go_fr: "fr",
  got_de: "de",
  hal_ua: "uk",
  he_il: "iw",
  hn_no: "no",
  io_en: "eo",
  isv: "sl",
  jbo_en: "en",
  jv_id: "jw",
  ksh: "de",
  kw_gb: "cy",
  lol_us: "en",
  lzh: "zh-TW",
  nah: "nhe",
  nds_de: "de",
  nl_be: "nl",
  nn_no: "no",
  ovd: "sv",
  pls: "pl",
  pt_br: "pt",
  pt_pt: "pt-PT",
  qcb_es: "es",
  qid: "id",
  qya_aa: "en",
  rpr: "ru",
  ry_ua: "uk",
  sr_cs: "sr",
  sr_sp: "sr",
  sxu: "de",
  tlh_aa: "en",
  tok: "en",
  tzo_mx: "es",
  val_es: "ca",
  vp_vl: "en",
  vro: "et",
  zh_cn: "zh-CN",
  zh_hk: "yue",
  zh_tw: "zh-TW",
  zlm_arab: "ms-Arab",
};

const noNetworkLocales = new Set([
  "en_au", "en_ca", "en_gb", "en_nz", "en_pt", "en_ud", "enp", "enws",
  "lol_us",
]);

const manualOnlyLocales = new Set(["jbo_en", "qya_aa", "tlh_aa", "tok", "vp_vl"]);

// Same-language Minecraft variants can safely reuse the newly translated
// strings from their closest complete locale without another external call.
const localSourceLocales = {
  sr_sp: "sr_cs",
  tl_ph: "fil_ph",
  val_es: "ca_es",
};

const reference = JSON.parse(fs.readFileSync(referenceFile, "utf8"));
const referenceKeys = Object.keys(reference);
const files = fs.readdirSync(langDir).filter((file) => file.endsWith(".json")).sort();
const reports = [];
const unresolved = [];

function replaceWords(value, replacements) {
  let result = value;
  for (const [from, to] of replacements) {
    result = result.replace(new RegExp(`\\b${from}\\b`, "gi"), (match) => {
      if (match === match.toUpperCase()) return to.toUpperCase();
      if (match[0] === match[0].toUpperCase()) return to[0].toUpperCase() + to.slice(1);
      return to;
    });
  }
  return result;
}

function britishEnglish(value) {
  return replaceWords(value, [
    ["synchronizes", "synchronises"], ["synchronize", "synchronise"],
    ["synchronizing", "synchronising"], ["armor", "armour"],
    ["behavior", "behaviour"], ["center", "centre"], ["color", "colour"],
  ]);
}

function pirateEnglish(value) {
  let result = replaceWords(value, [
    ["settings", "articles"], ["setting", "article"], ["hive", "crew"], ["group", "crew"],
    ["members", "crewmates"], ["member", "crewmate"], ["teammates", "crewmates"],
    ["teammate", "crewmate"], ["inventory", "cargo"], ["items", "loot"],
    ["item", "loot"], ["damage", "wounds"], ["death", "doom"],
    ["all", "all"], ["none", "naught"], ["underwater", "beneath the waves"],
    ["sound", "noise"], ["sounds", "noises"], ["hostile", "enemy"],
    ["neutral", "peaceful"], ["failed", "went awry"], ["removed", "plundered"],
    ["remove", "plunder"], ["saved", "logged"], ["save", "log"],
  ]);
  result = result.replace(/\bthe\b/gi, "th'").replace(/\band\b/gi, "an'")
    .replace(/\bto\b/gi, "t'").replace(/\bwith\b/gi, "wit'")
    .replace(/ing\b/gi, "in'");
  return result;
}

function anglishEnglish(value) {
  return replaceWords(value, [
    ["settings", "setthings"], ["setting", "setthing"], ["effects", "workings"],
    ["effect", "working"], ["inventory", "stash"], ["hive", "band"], ["group", "band"],
    ["members", "fellows"], ["member", "fellow"], ["teammates", "fellows"],
    ["teammate", "fellow"], ["damage", "harm"], ["affinity", "kinship"],
    ["volume", "loudness"], ["location", "stead"], ["progression", "forthgoing"],
    ["audio", "sound"], ["random", "chance-chosen"], ["persisted", "written"],
    ["applied", "set"], ["failed", "misfell"], ["hostile", "foe"],
    ["neutral", "unfoe"], ["advancements", "furtherings"], ["advancement", "furthering"],
  ]);
}

function shakespeareEnglish(value) {
  let result = replaceWords(value, [
    ["settings", "decrees"], ["setting", "decree"], ["hive", "fellowship"], ["group", "fellowship"],
    ["members", "comrades"], ["member", "comrade"], ["teammates", "comrades"],
    ["teammate", "comrade"], ["inventory", "satchel"], ["damage", "harm"],
    ["none", "naught"], ["failed", "couldst not"], ["removed", "banished"],
    ["remove", "banish"], ["all", "all"], ["death", "demise"],
  ]);
  result = result.replace(/\byour\b/gi, "thy").replace(/\byou\b/gi, "thou")
    .replace(/\bdoes\b/gi, "doth").replace(/\bhas\b/gi, "hath")
    .replace(/\bis not\b/gi, "be not").replace(/\bare not\b/gi, "be not");
  return result;
}

function lolcatEnglish(value) {
  return replaceWords(value, [
    ["settings", "settingz"], ["setting", "setting"], ["synchronizes", "syncz"],
    ["synchronize", "sync"], ["effects", "efekts"], ["effect", "efekt"],
    ["hive", "squad"], ["group", "squad"], ["members", "frenz"], ["member", "fren"],
    ["teammates", "frenz"], ["teammate", "fren"], ["inventory", "bag"],
    ["damage", "ouchies"], ["shared", "shard"], ["all", "all"],
    ["none", "nuffin"], ["underwater", "undrwater"], ["sounds", "noisez"],
    ["sound", "noize"], ["the", "teh"], ["to", "2"], ["for", "4"],
    ["with", "wif"], ["because", "bcuz"], ["your", "ur"], ["you", "u"],
    ["are", "r"], ["is", "iz"], ["and", "n"], ["of", "ov"],
  ]);
}

const upsideDownMap = new Map([..."abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789!?.,'()[]{}"]
  .map((char, index) => [char, [..."ɐqɔpǝɟƃɥᴉɾʞlɯuodbɹsʇnʌʍxʎz∀ꓭƆᗡƎℲ⅁HIſꓘꓶWNOԀÒᴚSꓕՈΛMX⅄Z0ƖᄅƐㄣϛ9ㄥ86¡¿˙,'()[]{}"][index] ?? char]));

function upsideDownEnglish(value) {
  const protectedParts = [];
  const protectedValue = value.replace(/%(?:\d+\$)?[a-zA-Z]|%%/g, (match) => {
    protectedParts.push(match);
    return String.fromCodePoint(0xE000 + protectedParts.length - 1);
  });
  let result = [...protectedValue].reverse().map((char) => upsideDownMap.get(char) ?? char).join("");
  for (let index = 0; index < protectedParts.length; index++) {
    result = result.replaceAll(String.fromCodePoint(0xE000 + index), protectedParts[index]);
  }
  return result;
}

function oldIndonesian(value) {
  return value.replace(/u/gi, (m) => m === "U" ? "OE" : "oe")
    .replace(/j/gi, (m) => m === "J" ? "DJ" : "dj")
    .replace(/y/gi, (m) => m === "Y" ? "J" : "j")
    .replace(/c/gi, (m) => m === "C" ? "TJ" : "tj");
}

function transliterate(value, pairs) {
  const map = new Map();
  for (const [source, target] of pairs) {
    map.set(source, target);
    map.set(source.toUpperCase(), target.length > 0 ? target[0].toUpperCase() + target.slice(1) : "");
  }
  return [...value].map((character) => map.get(character) ?? character).join("");
}

function belarusianLatin(value) {
  return transliterate(value, [
    ["а", "a"], ["б", "b"], ["в", "v"], ["г", "h"], ["ґ", "g"], ["д", "d"],
    ["е", "je"], ["ё", "jo"], ["ж", "ž"], ["з", "z"], ["і", "i"], ["й", "j"],
    ["к", "k"], ["л", "l"], ["м", "m"], ["н", "n"], ["о", "o"], ["п", "p"],
    ["р", "r"], ["с", "s"], ["т", "t"], ["у", "u"], ["ў", "ŭ"], ["ф", "f"],
    ["х", "ch"], ["ц", "c"], ["ч", "č"], ["ш", "š"], ["ы", "y"], ["ь", ""],
    ["э", "e"], ["ю", "ju"], ["я", "ja"],
  ]);
}

function serbianLatin(value) {
  return transliterate(value, [
    ["а", "a"], ["б", "b"], ["в", "v"], ["г", "g"], ["д", "d"], ["ђ", "đ"],
    ["е", "e"], ["ж", "ž"], ["з", "z"], ["и", "i"], ["ј", "j"], ["к", "k"],
    ["л", "l"], ["љ", "lj"], ["м", "m"], ["н", "n"], ["њ", "nj"], ["о", "o"],
    ["п", "p"], ["р", "r"], ["с", "s"], ["т", "t"], ["ћ", "ć"], ["у", "u"],
    ["ф", "f"], ["х", "h"], ["ц", "c"], ["ч", "č"], ["џ", "dž"], ["ш", "š"],
  ]);
}

function normalizeLocaleScript(locale, value) {
  if (locale === "be_latn") return belarusianLatin(value);
  if (locale === "sr_cs" || locale === "sr_sp") return serbianLatin(value);
  return value;
}

function postProcess(locale, value) {
  if (["en_au", "en_gb", "en_nz"].includes(locale)) return britishEnglish(value);
  if (locale === "en_pt") return pirateEnglish(value);
  if (locale === "en_ud") return upsideDownEnglish(value);
  if (locale === "enp") return anglishEnglish(value);
  if (locale === "enws") return shakespeareEnglish(value);
  if (locale === "lol_us") return lolcatEnglish(value);
  if (locale === "qid") return oldIndonesian(value);
  return normalizeLocaleScript(locale, value);
}

function protect(value) {
  const tokens = [];
  const text = value.replace(/%(?:\d+\$)?[a-zA-Z]|%%/g, (match) => {
    const token = String.fromCodePoint(0xE000 + tokens.length);
    tokens.push([token, match]);
    return token;
  });
  return { text, restore: (translated) => tokens.reduce((result, [token, original]) =>
    result.replaceAll(token, original), translated) };
}

function sourcePlaceholders(value) {
  return [...value.matchAll(/%(?:\d+\$)?[a-zA-Z]|%%/g)].map((match) => match[0]);
}

function repairLegacyPlaceholderTokens(key, value) {
  const expected = sourcePlaceholders(reference[key] ?? "");
  if (expected.length === 0) return value;
  const upsideDigits = { "0": 0, "Ɩ": 1, "ᄅ": 2, "Ɛ": 3, "ㄣ": 4, "ϛ": 5, "9": 6, "ㄥ": 7, "8": 8, "6": 9 };
  return value
    .replace(/__[\p{L}]*(\d+)__/gu, (token, digits) => expected[Number(digits.at(-1))] ?? token)
    .replace(/¤([^¤])¤/gu, (token, digit) => expected[upsideDigits[digit]] ?? token);
}

async function translateBatch(values, target) {
  if (target === "en") return values;
  const protectedValues = values.map(protect);
  const separator = "🧩🛑🧩";
  const delimiter = `\n${separator}\n`;
  const googleTranslate = async (text) => {
    const body = new URLSearchParams({ client: "gtx", sl: "en", tl: target, dt: "t", q: text });
    let lastError;
    for (let attempt = 1; attempt <= 6; attempt++) {
      try {
        const response = await fetch(googleEndpoint, {
          method: "POST",
          headers: { "content-type": "application/x-www-form-urlencoded;charset=UTF-8" },
          body,
        });
        if (!response.ok) {
          const error = new Error(`HTTP ${response.status} ${response.statusText}`);
          error.status = response.status;
          throw error;
        }
        const payload = await response.json();
        return payload[0].map((segment) => segment[0]).join("");
      } catch (error) {
        lastError = error;
        if (error.status === 429) {
          throw new Error("Google Translate rate limit reached; stop and resume after the block expires.", { cause: error });
        }
        const delay = attempt * 1000;
        await new Promise((resolve) => setTimeout(resolve, delay));
      }
    }
    throw lastError;
  };

  const combined = await googleTranslate(protectedValues.map(({ text }) => text).join(delimiter));
  const translated = combined.split(new RegExp(`\\s*${separator}\\s*`));
  if (translated.length === values.length) {
    return translated.map((value, index) => protectedValues[index].restore(value.trim()));
  }

  console.warn(`Batch separator changed for ${target}; retrying ${values.length} strings individually.`);
  const results = new Array(values.length);
  let nextIndex = 0;
  const workers = Array.from({ length: 2 }, async () => {
    while (nextIndex < protectedValues.length) {
      const index = nextIndex++;
      const translatedValue = await googleTranslate(protectedValues[index].text);
      results[index] = protectedValues[index].restore(translatedValue.trim());
      await new Promise((resolve) => setTimeout(resolve, 250));
    }
  });
  await Promise.all(workers);
  return results;
}

function serialize(document, locale) {
  const newline = locale === "en_ud" ? "\r\n" : "\n";
  return `${JSON.stringify(document, null, 2).replaceAll("\n", newline)}${newline}`;
}

for (const file of files) {
  const locale = path.basename(file, ".json");
  if (locale === "en_us" || locale === "pt_br") continue;
  if (onlyLocales && !onlyLocales.has(locale)) continue;
  const filePath = path.join(langDir, file);
  const document = JSON.parse(fs.readFileSync(filePath, "utf8"));
  let repaired = 0;
  for (const key of referenceKeys) {
    if (!(key in document)) continue;
    const repairedValue = repairLegacyPlaceholderTokens(key, document[key]);
    const normalizedValue = normalizeLocaleScript(locale, repairedValue);
    if (normalizedValue !== document[key]) {
      document[key] = normalizedValue;
      repaired++;
    }
  }
  const missing = referenceKeys.filter((key) => !(key in document));
  if (missing.length === 0) {
    if (repaired > 0 && !dryRun) {
      const ordered = Object.fromEntries(referenceKeys.map((key) => [key, document[key]]));
      fs.writeFileSync(filePath, serialize(ordered, locale), "utf8");
      console.log(`${locale}: repaired/normalized ${repaired} local value(s)`);
    }
    continue;
  }

  if (dryRun) {
    reports.push(`${locale}: ${missing.length} missing key(s)`);
    console.log(reports.at(-1));
    continue;
  }
  if (manualOnlyLocales.has(locale) && !englishFallback) {
    unresolved.push(`${locale}: ${missing.length} key(s)`);
    console.warn(`${locale}: requires a manual constructed-language translation; left unchanged.`);
    continue;
  }

  const target = targetOverrides[locale] ?? locale.split("_")[0];
  const sourceValues = missing.map((key) => reference[key]);
  const localSource = localSourceLocales[locale];
  const localSourceDocument = localSource
    ? JSON.parse(fs.readFileSync(path.join(langDir, `${localSource}.json`), "utf8"))
    : null;
  const translatedValues = localSource
    ? missing.map((key) => localSourceDocument[key])
    : englishFallback || noNetworkLocales.has(locale)
      ? sourceValues
      : await translateBatch(sourceValues, target);
  for (let index = 0; index < missing.length; index++) {
    document[missing[index]] = postProcess(locale, translatedValues[index]);
  }

  const ordered = Object.fromEntries(referenceKeys.map((key) => [key, document[key]]));
  if (!dryRun) fs.writeFileSync(filePath, serialize(ordered, locale), "utf8");
  reports.push(`${locale}: ${missing.length} key(s) via ${localSource ? `local/${localSource}` : englishFallback || noNetworkLocales.has(locale) ? "English fallback" : `google/${target}`}`);
  console.log(reports.at(-1));
  if (!localSource && !englishFallback && !noNetworkLocales.has(locale)) {
    await new Promise((resolve) => setTimeout(resolve, 1000));
  }
}

console.log(`${dryRun ? "Would update" : "Updated"} ${reports.length} locale(s).`);
if (unresolved.length > 0) {
  console.error(`Manual translation required for ${unresolved.join(", ")}.`);
  process.exitCode = 1;
}
