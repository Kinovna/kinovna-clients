// TV-only texts (`tv.*`), added to the shared dictionaries of @kinovna/core.
// Shared formulations (genres, roles, errors…) come from the core locales.

import { i18n, LANGUAGES, setLocale, type Dictionary } from '@kinovna/core';

const en: Dictionary = {
	connect: {
		title: 'Connect to your server',
		hint: 'Enter the address of your Kinovna server, e.g. 192.168.1.10 or kinovna.home:8096.',
		address: 'Server address',
		submit: 'Connect',
		invalid: 'This is not a valid address.',
		failed: 'No Kinovna server answers at {server}.',
		needsSetup: 'The server is not set up yet. Finish the setup in a web browser at {server}.'
	},
	pair: {
		title: 'Sign in to {server}',
		step1: 'On your phone or computer open',
		step2: 'and enter the code',
		scan: 'Or scan the QR code with your phone',
		expires: 'The code is valid for {minutes} min',
		expired: 'The code has expired.',
		newCode: 'New code',
		changeServer: 'Change server'
	},
	offline: {
		title: 'Server is not reachable',
		hint: '{server} does not answer. Reconnecting automatically…',
		retry: 'Try again',
		changeServer: 'Change server'
	},
	exit: {
		title: 'Exit Kinovna?',
		confirm: 'Exit',
		cancel: 'Stay'
	},
	keyboard: { open: 'Press OK to type' },
	library: {
		search: 'Search',
		allGenres: 'All genres',
		clearFilters: 'Clear filters',
		order: {
			title: { asc: 'A–Z', desc: 'Z–A' },
			year: { asc: 'Oldest first', desc: 'Newest first' },
			added: { asc: 'Oldest additions first', desc: 'Recently added first' },
			rating: { asc: 'Lowest rated first', desc: 'Best rated first' }
		}
	},
	item: {
		favorite: 'Favourite',
		watchlist: 'Watchlist',
		crew: 'Crew',
		season: 'Season {number}',
		specials: 'Specials'
	},
	player: {
		audio: 'Audio',
		channels: { '1': 'mono', '2': 'stereo', '6': '5.1', '8': '7.1' },
		commentary: 'commentary',
		playNext: 'Play now',
		otherVersion: 'Other version',
		imageSubtitles: 'Picture subtitles, this TV cannot show them',
		externalSubtitles: 'External file',
		endedEarly: 'The stream stopped before the end of the title.'
	},
	profile: {
		server: 'Server',
		changeServer: 'Change server',
		version: 'App version {version}'
	}
};

const cs: Dictionary = {
	connect: {
		title: 'Připojení k serveru',
		hint: 'Zadejte adresu svého serveru Kinovna, např. 192.168.1.10 nebo kinovna.doma:8096.',
		address: 'Adresa serveru',
		submit: 'Připojit',
		invalid: 'Tohle není platná adresa.',
		failed: 'Na adrese {server} neodpovídá žádný server Kinovna.',
		needsSetup: 'Server ještě není nastavený. Dokončete nastavení ve webovém prohlížeči na {server}.'
	},
	pair: {
		title: 'Přihlášení na server {server}',
		step1: 'V telefonu nebo počítači otevřete',
		step2: 'a zadejte kód',
		scan: 'Nebo naskenujte QR kód telefonem',
		expires: 'Kód platí {minutes} min',
		expired: 'Platnost kódu vypršela.',
		newCode: 'Nový kód',
		changeServer: 'Změnit server'
	},
	offline: {
		title: 'Server není dostupný',
		hint: '{server} neodpovídá. Automaticky se znovu připojuji…',
		retry: 'Zkusit znovu',
		changeServer: 'Změnit server'
	},
	exit: {
		title: 'Ukončit Kinovnu?',
		confirm: 'Ukončit',
		cancel: 'Zůstat'
	},
	keyboard: { open: 'Psaní spustíte tlačítkem OK' },
	library: {
		search: 'Hledat',
		allGenres: 'Všechny žánry',
		clearFilters: 'Zrušit filtry',
		order: {
			title: { asc: 'A–Z', desc: 'Z–A' },
			year: { asc: 'Nejstarší první', desc: 'Nejnovější první' },
			added: { asc: 'Nejdříve přidané první', desc: 'Naposledy přidané první' },
			rating: { asc: 'Nejhůře hodnocené první', desc: 'Nejlépe hodnocené první' }
		}
	},
	item: {
		favorite: 'Oblíbené',
		watchlist: 'Chci vidět',
		crew: 'Tvůrci',
		season: '{number}. řada',
		specials: 'Speciály'
	},
	player: {
		audio: 'Zvuk',
		channels: { '1': 'mono', '2': 'stereo', '6': '5.1', '8': '7.1' },
		commentary: 'komentář',
		playNext: 'Přehrát hned',
		otherVersion: 'Jiná verze',
		imageSubtitles: 'Obrázkové titulky, tato televize je neumí zobrazit',
		externalSubtitles: 'Externí soubor',
		endedEarly: 'Stream skončil před koncem titulu.'
	},
	profile: {
		server: 'Server',
		changeServer: 'Změnit server',
		version: 'Verze aplikace {version}'
	}
};

const sk: Dictionary = {
	connect: {
		title: 'Pripojenie k serveru',
		hint: 'Zadajte adresu svojho servera Kinovna, napr. 192.168.1.10 alebo kinovna.doma:8096.',
		address: 'Adresa servera',
		submit: 'Pripojiť',
		invalid: 'Toto nie je platná adresa.',
		failed: 'Na adrese {server} neodpovedá žiadny server Kinovna.',
		needsSetup: 'Server ešte nie je nastavený. Dokončite nastavenie vo webovom prehliadači na {server}.'
	},
	pair: {
		title: 'Prihlásenie na server {server}',
		step1: 'V telefóne alebo počítači otvorte',
		step2: 'a zadajte kód',
		scan: 'Alebo naskenujte QR kód telefónom',
		expires: 'Kód platí {minutes} min',
		expired: 'Platnosť kódu vypršala.',
		newCode: 'Nový kód',
		changeServer: 'Zmeniť server'
	},
	offline: {
		title: 'Server nie je dostupný',
		hint: '{server} neodpovedá. Automaticky sa znova pripájam…',
		retry: 'Skúsiť znova',
		changeServer: 'Zmeniť server'
	},
	exit: {
		title: 'Ukončiť Kinovnu?',
		confirm: 'Ukončiť',
		cancel: 'Zostať'
	},
	keyboard: { open: 'Písanie spustíte tlačidlom OK' },
	library: {
		search: 'Hľadať',
		allGenres: 'Všetky žánre',
		clearFilters: 'Zrušiť filtre',
		order: {
			title: { asc: 'A–Z', desc: 'Z–A' },
			year: { asc: 'Najstaršie prvé', desc: 'Najnovšie prvé' },
			added: { asc: 'Najskôr pridané prvé', desc: 'Naposledy pridané prvé' },
			rating: { asc: 'Najhoršie hodnotené prvé', desc: 'Najlepšie hodnotené prvé' }
		}
	},
	item: {
		favorite: 'Obľúbené',
		watchlist: 'Chcem vidieť',
		crew: 'Tvorcovia',
		season: '{number}. séria',
		specials: 'Špeciály'
	},
	player: {
		audio: 'Zvuk',
		channels: { '1': 'mono', '2': 'stereo', '6': '5.1', '8': '7.1' },
		commentary: 'komentár',
		playNext: 'Prehrať hneď',
		otherVersion: 'Iná verzia',
		imageSubtitles: 'Obrázkové titulky, tento televízor ich nevie zobraziť',
		externalSubtitles: 'Externý súbor',
		endedEarly: 'Stream skončil pred koncom titulu.'
	},
	profile: {
		server: 'Server',
		changeServer: 'Zmeniť server',
		version: 'Verzia aplikácie {version}'
	}
};

i18n.extend('en', { tv: en });
i18n.extend('cs', { tv: cs });
i18n.extend('sk', { tv: sk });

/** Language of the TV, when the interface has it (used until the user's choice is known). */
export function systemLanguage(): string | null {
	const code = (globalThis.navigator?.language ?? '').slice(0, 2).toLowerCase();
	return (LANGUAGES as readonly string[]).includes(code) ? code : null;
}

setLocale(systemLanguage() ?? 'en');
