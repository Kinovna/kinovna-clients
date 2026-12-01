#!/usr/bin/env python3
"""Translation catalog of the Apple clients (Shared/Localizable.xcstrings) generated from the dictionary below.

  python clients/apple/scripts/make-strings.py

Keys are the English texts from the code (`Text("Play")`, `String(localized:)`); interpolation per Swift:
String → %@, integer → %lld. New text: add it here and run the script again.
"""

import json
import os

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")

# English key: (Czech, Slovak)
STRINGS = {
    # server and sign-in
    "Enter the address of your Kinovna server.": ("Zadejte adresu svého serveru Kinovna.", "Zadajte adresu svojho servera Kinovna."),
    "Server address": ("Adresa serveru", "Adresa servera"),
    "Connect": ("Připojit", "Pripojiť"),
    "Sign in": ("Přihlášení", "Prihlásenie"),
    "Username": ("Uživatelské jméno", "Používateľské meno"),
    "Password": ("Heslo", "Heslo"),
    "Change server": ("Změnit server", "Zmeniť server"),
    "Approve this code in Kinovna on your phone or computer (Profile → Pair TV).": (
        "Schvalte tento kód v Kinovně na telefonu nebo počítači (Profil → Spárovat TV).",
        "Schváľte tento kód v Kinovni na telefóne alebo počítači (Profil → Spárovať TV).",
    ),
    # errors
    "Invalid server address.": ("Tohle není platná adresa serveru.", "Toto nie je platná adresa servera."),
    "No Kinovna server at this address.": ("Na této adrese není server Kinovna.", "Na tejto adrese nie je server Kinovna."),
    "No server selected.": ("Není zvolený server.", "Nie je zvolený server."),
    "Please sign in again.": ("Přihlaste se prosím znovu.", "Prihláste sa prosím znova."),
    "Server error (%lld).": ("Chyba serveru (%lld).", "Chyba servera (%lld)."),
    "Wrong username or password.": ("Nesprávné jméno nebo heslo.", "Nesprávne meno alebo heslo."),
    "This account is disabled.": ("Tento účet je zablokovaný.", "Tento účet je zablokovaný."),
    "You don't have permission to do this.": ("K této akci nemáte oprávnění.", "Na túto akciu nemáte oprávnenie."),
    "Not found.": ("Nenalezeno.", "Nenájdené."),
    "The code has expired.": ("Platnost kódu vypršela.", "Platnosť kódu vypršala."),
    "Something went wrong.": ("Něco se nepovedlo.", "Niečo sa nepodarilo."),
    "Something went wrong": ("Něco se nepovedlo", "Niečo sa nepodarilo"),
    "The server is not reachable.": ("Server není dostupný.", "Server nie je dostupný."),
    "Try again": ("Opakovat", "Opakovať"),
    # tabs
    "Home": ("Domů", "Domov"),
    "Library": ("Knihovna", "Knižnica"),
    "Search": ("Hledat", "Hľadať"),
    "Lists": ("Seznamy", "Zoznamy"),
    "Profile": ("Profil", "Profil"),
    # home, library, search
    "Your library is empty": ("Knihovna je prázdná", "Knižnica je prázdna"),
    "Add media on the server and it will show up here.": (
        "Přidejte média na serveru a objeví se tady.",
        "Pridajte médiá na serveri a objavia sa tu.",
    ),
    "Nothing here yet.": ("Zatím tu nic není.", "Zatiaľ tu nič nie je."),
    "Type": ("Druh", "Druh"),
    "Movies": ("Filmy", "Filmy"),
    "Series": ("Seriály", "Seriály"),
    "No titles match the filter.": ("Filtru neodpovídá žádný titul.", "Filtru nezodpovedá žiadny titul."),
    "Sort by": ("Řadit podle", "Zoradiť podľa"),
    "Recently added": ("Naposledy přidané", "Naposledy pridané"),
    "Title": ("Název", "Názov"),
    "Year": ("Rok", "Rok"),
    "Rating": ("Hodnocení", "Hodnotenie"),
    "Genre": ("Žánr", "Žáner"),
    "All genres": ("Všechny žánry", "Všetky žánre"),
    "Search the library": ("Hledání v knihovně", "Hľadanie v knižnici"),
    "Find movies and series by title.": ("Najděte filmy a seriály podle názvu.", "Nájdite filmy a seriály podľa názvu."),
    "Movies and series": ("Filmy a seriály", "Filmy a seriály"),
    "No results.": ("Nic nenalezeno.", "Nič sa nenašlo."),
    "Show all": ("Zobrazit vše", "Zobraziť všetko"),
    # cards and actions
    "Play": ("Přehrát", "Prehrať"),
    "Play from beginning": ("Přehrát od začátku", "Prehrať od začiatku"),
    "From beginning": ("Od začátku", "Od začiatku"),
    "Resume %@": ("Pokračovat od %@", "Pokračovať od %@"),
    "Details": ("Podrobnosti", "Podrobnosti"),
    "Go to series": ("Přejít na seriál", "Prejsť na seriál"),
    "Season %lld": ("Řada %lld", "Séria %lld"),
    "Mark as watched": ("Označit jako zhlédnuté", "Označiť ako pozreté"),
    "Mark as unwatched": ("Označit jako nezhlédnuté", "Označiť ako nepozreté"),
    "Add to favorites": ("Přidat do oblíbených", "Pridať do obľúbených"),
    "Remove from favorites": ("Odebrat z oblíbených", "Odobrať z obľúbených"),
    "Add to watchlist": ("Přidat do Chci vidět", "Pridať do Chcem vidieť"),
    "Remove from watchlist": ("Odebrat z Chci vidět", "Odobrať z Chcem vidieť"),
    "Remove from list": ("Odebrat ze seznamu", "Odobrať zo zoznamu"),
    # detail
    "Favorite": ("Oblíbené", "Obľúbené"),
    "Watchlist": ("Chci vidět", "Chcem vidieť"),
    "Watched": ("Zhlédnuto", "Pozreté"),
    "On": ("Zapnuto", "Zapnuté"),
    "Off": ("Vypnuto", "Vypnuté"),
    "Add to list": ("Přidat do seznamu", "Pridať do zoznamu"),
    "Version": ("Verze", "Verzia"),
    "Versions": ("Verze", "Verzie"),
    "Automatic": ("Automaticky", "Automaticky"),
    "Technical details": ("Technické údaje", "Technické údaje"),
    "Unavailable": ("Nedostupné", "Nedostupné"),
    "Audio: %@": ("Zvuk: %@", "Zvuk: %@"),
    "Subtitles: %@": ("Titulky: %@", "Titulky: %@"),
    "Created by %@": ("Tvůrci: %@", "Tvorcovia: %@"),
    "Directed by %@": ("Režie: %@", "Réžia: %@"),
    "Missing": ("Chybí", "Chýba"),
    "Cast & crew": ("Herci a tvůrci", "Herci a tvorcovia"),
    "Director": ("Režie", "Réžia"),
    "Creator": ("Tvůrce", "Tvorca"),
    "Writer": ("Scénář", "Scenár"),
    # person
    "In the library": ("V knihovně", "V knižnici"),
    "Show more": ("Zobrazit víc", "Zobraziť viac"),
    "Show less": ("Zobrazit méně", "Zobraziť menej"),
    "Born %@ (age %lld)": ("Narozen(a) %@ (věk %lld)", "Narodený(á) %@ (vek %lld)"),
    "Acting": ("Herectví", "Herectvo"),
    "Directing": ("Režie", "Réžia"),
    "Writing": ("Scénář", "Scenár"),
    "Production": ("Produkce", "Produkcia"),
    # lists
    "Favorites": ("Oblíbené", "Obľúbené"),
    "My lists": ("Moje seznamy", "Moje zoznamy"),
    "Shared with me": ("Sdílené se mnou", "Zdieľané so mnou"),
    "New list": ("Nový seznam", "Nový zoznam"),
    "The list is empty": ("Seznam je prázdný", "Zoznam je prázdny"),
    "Add titles from their detail page.": ("Tituly přidáte z jejich detailu.", "Tituly pridáte z ich detailu."),
    "Edit": ("Upravit", "Upraviť"),
    "Rename": ("Přejmenovat", "Premenovať"),
    "Rename list": ("Přejmenovat seznam", "Premenovať zoznam"),
    "Share with everyone": ("Sdílet se všemi", "Zdieľať so všetkými"),
    "Make private": ("Nastavit jako soukromý", "Nastaviť ako súkromný"),
    "Delete list": ("Smazat seznam", "Zmazať zoznam"),
    "Delete the list %@?": ("Smazat seznam %@?", "Zmazať zoznam %@?"),
    "Delete": ("Smazat", "Zmazať"),
    "Name": ("Název", "Názov"),
    "Visible to all users": ("Viditelný pro všechny uživatele", "Viditeľný pre všetkých používateľov"),
    "Create": ("Vytvořit", "Vytvoriť"),
    "Cancel": ("Zrušit", "Zrušiť"),
    "Save": ("Uložit", "Uložiť"),
    "Done": ("Hotovo", "Hotovo"),
    "You have no lists yet.": ("Zatím nemáte žádné seznamy.", "Zatiaľ nemáte žiadne zoznamy."),
    # profile
    "Signed in as": ("Přihlášen(a) jako", "Prihlásený(á) ako"),
    "Role": ("Role", "Rola"),
    "Language": ("Jazyk", "Jazyk"),
    "Server default": ("Výchozí jazyk serveru", "Predvolený jazyk servera"),
    "Language of titles, descriptions and server messages.": (
        "Jazyk názvů, popisů a zpráv ze serveru.",
        "Jazyk názvov, popisov a správ zo servera.",
    ),
    "Pair TV": ("Spárovat TV", "Spárovať TV"),
    "Pair": ("Spárovat", "Spárovať"),
    "Code from the TV": ("Kód z televize", "Kód z televízora"),
    "Enter the code you see on the TV.": ("Zadejte kód, který vidíte na televizi.", "Zadajte kód, ktorý vidíte na televízore."),
    "The TV is paired and will sign in shortly.": ("Televize je spárovaná, za chvíli se přihlásí.", "Televízor je spárovaný, o chvíľu sa prihlási."),
    "The code is invalid or has expired.": ("Kód je neplatný nebo už vypršel.", "Kód je neplatný alebo už vypršal."),
    "Change password": ("Změnit heslo", "Zmeniť heslo"),
    "Current password": ("Současné heslo", "Súčasné heslo"),
    "New password": ("Nové heslo", "Nové heslo"),
    "Repeat new password": ("Nové heslo znovu", "Nové heslo znova"),
    "The passwords do not match.": ("Hesla se neshodují.", "Heslá sa nezhodujú."),
    "At least 8 characters. Other devices will be signed out.": (
        "Alespoň 8 znaků. Ostatní zařízení se odhlásí.",
        "Aspoň 8 znakov. Ostatné zariadenia sa odhlásia.",
    ),
    "The current password is wrong.": ("Současné heslo není správné.", "Súčasné heslo nie je správne."),
    # audio and subtitles (texts as on the web, tracks.*)
    "Default audio and subtitle language in all apps. What you pick in the player for a particular movie or series wins.": (
        "Výchozí jazyk zvuku a titulků ve všech aplikacích. Co zvolíte v přehrávači u konkrétního filmu nebo seriálu, má přednost.",
        "Predvolený jazyk zvuku a titulkov vo všetkých aplikáciách. Čo zvolíte v prehrávači pri konkrétnom filme alebo seriáli, má prednosť.",
    ),
    "Audio language": ("Jazyk zvuku", "Jazyk zvuku"),
    "In this order; when no track matches, the file's default track plays.": (
        "V tomto pořadí; když stopa v žádném z nich není, hraje výchozí stopa souboru.",
        "V tomto poradí; keď stopa nie je v žiadnom z nich, hrá predvolená stopa súboru.",
    ),
    "Subtitle language": ("Jazyk titulků", "Jazyk titulkov"),
    "Interface language (%@)": ("Podle jazyka rozhraní (%@)", "Podľa jazyka rozhrania (%@)"),
    "Add language…": ("Přidat jazyk…", "Pridať jazyk…"),
    "Move up": ("Posunout výš", "Posunúť vyššie"),
    "Forced only (foreign parts)": ("Jen nucené (překlad cizích pasáží)", "Len vynútené (preklad cudzích pasáží)"),
    "When audio is not in my language": ("Když zvuk není v mém jazyce", "Keď zvuk nie je v mojom jazyku"),
    "Always": ("Vždy", "Vždy"),
    "Subtitles never turn on by themselves, not even forced ones.": (
        "Titulky se samy nezapnou, ani nucené.",
        "Titulky sa samy nezapnú, ani vynútené.",
    ),
    "Only forced subtitles that translate foreign-language parts turn on.": (
        "Zapnou se jen nucené titulky, které překládají cizojazyčné pasáže.",
        "Zapnú sa len vynútené titulky, ktoré prekladajú cudzojazyčné pasáže.",
    ),
    "When the audio is in none of your audio languages, subtitles in your subtitle language turn on.": (
        "Když zvuk není v žádném z vašich jazyků zvuku, zapnou se titulky v jazyce titulků.",
        "Keď zvuk nie je v žiadnom z vašich jazykov zvuku, zapnú sa titulky v jazyku titulkov.",
    ),
    "Subtitles in your subtitle language always turn on when the file has them.": (
        "Titulky v jazyce titulků se zapnou vždy, když je soubor má.",
        "Titulky v jazyku titulkov sa zapnú vždy, keď ich súbor má.",
    ),
    "A track picked manually in the player is remembered for that movie or series.": (
        "Ruční volba stopy v přehrávači se zapamatuje pro daný film nebo seriál.",
        "Ručná voľba stopy v prehrávači sa zapamätá pre daný film alebo seriál.",
    ),
    "Audio and subtitle settings saved": ("Nastavení zvuku a titulků uloženo", "Nastavenie zvuku a titulkov uložené"),
    # subtitle appearance (texts as on the web, tracks.look* and player.subtitle*)
    "Subtitle look": ("Vzhled titulků", "Vzhľad titulkov"),
    "This is how subtitles will look.": ("Takhle budou vypadat titulky.", "Takto budú vyzerať titulky."),
    "Size": ("Velikost", "Veľkosť"),
    "Colour": ("Barva", "Farba"),
    "Bold": ("Tučně", "Tučné"),
    "Style": ("Styl", "Štýl"),
    "Outline": ("Obrys", "Obrys"),
    "Shadow": ("Stín", "Tieň"),
    "Background": ("Podklad", "Podklad"),
    "Plain": ("Bez efektu", "Bez efektu"),
    "Height": ("Výška", "Výška"),
    "Lower": ("Níž", "Nižšie"),
    "Higher": ("Výš", "Vyššie"),
    "Reset": ("Obnovit", "Obnoviť"),
    "Applies in all apps, to text subtitles.": (
        "Platí ve všech aplikacích, pro textové titulky.",
        "Platí vo všetkých aplikáciách, pre textové titulky.",
    ),
    "Subtitle look saved": ("Vzhled titulků uložen", "Vzhľad titulkov uložený"),
    "Devices": ("Zařízení", "Zariadenia"),
    "This device": ("Toto zařízení", "Toto zariadenie"),
    "Remove": ("Odebrat", "Odobrať"),
    "Server": ("Server", "Server"),
    "App version": ("Verze aplikace", "Verzia aplikácie"),
    "Sign out": ("Odhlásit se", "Odhlásiť sa"),
    "Sign out of Kinovna on this device?": ("Odhlásit se z Kinovny na tomto zařízení?", "Odhlásiť sa z Kinovne na tomto zariadení?"),
    # player
    "This title cannot be played on this device.": ("Tento titul nejde na tomto zařízení přehrát.", "Tento titul sa nedá na tomto zariadení prehrať."),
    "This title cannot be played": ("Titul nejde přehrát", "Titul sa nedá prehrať"),
    "Playback failed": ("Přehrávání selhalo", "Prehrávanie zlyhalo"),
    "Playback failed.": ("Přehrávání selhalo.", "Prehrávanie zlyhalo."),
    "Subtitles could not be loaded.": ("Titulky se nepodařilo načíst.", "Titulky sa nepodarilo načítať."),
    "Close": ("Zavřít", "Zavrieť"),
    "Up next": ("Další na řadě", "Ďalej nasleduje"),
    "Starts in %lld s": ("Začne za %lld s", "Začne o %lld s"),
    "Play now": ("Přehrát hned", "Prehrať hneď"),
    "Next episode": ("Další epizoda", "Ďalšia epizóda"),
    "Audio and subtitles": ("Zvuk a titulky", "Zvuk a titulky"),
    "Audio": ("Zvuk", "Zvuk"),
    "Subtitles": ("Titulky", "Titulky"),
    "Commentary": ("komentář", "komentár"),
    "Forced": ("vynucené", "vynútené"),
    "SDH": ("pro neslyšící", "pre nepočujúcich"),
    # profiles and parental lock (texts as on the web, profiles.* and parental.*)
    "Who's watching?": ("Kdo se dívá?", "Kto sa pozerá?"),
    "Switch profile": ("Přepnout profil", "Prepnúť profil"),
    "Current profile": ("Aktuální profil", "Aktuálny profil"),
    "Continue": ("Pokračovat", "Pokračovať"),
    "Profiles and the PIN are managed in Kinovna on the web.": (
        "Profily a PIN se spravují v Kinovně na webu.",
        "Profily a PIN sa spravujú v Kinovni na webe.",
    ),
    "Locked": ("Zamčeno", "Zamknuté"),
    "Unlock title": ("Odemknout titul", "Odomknúť titul"),
    "This title is locked by the parental lock. Enter the account PIN to play it.": (
        "Titul je zamčený rodičovským zámkem. Pro přehrání zadejte PIN účtu.",
        "Titul je zamknutý rodičovským zámkom. Na prehranie zadajte PIN účtu.",
    ),
    "Unlock": ("Odemknout", "Odomknúť"),
    "Delete digit": ("Smazat číslici", "Zmazať číslicu"),
    "Wrong PIN.": ("Nesprávný PIN.", "Nesprávny PIN."),
    "Too many wrong attempts. Try again later.": (
        "Příliš mnoho chybných pokusů. Zkuste to později.",
        "Príliš veľa chybných pokusov. Skúste to neskôr.",
    ),
    "The account has no PIN set. Ask the account owner to set one.": (
        "Účet nemá nastavený PIN. Požádejte majitele účtu, aby ho nastavil.",
        "Účet nemá nastavený PIN. Požiadajte majiteľa účtu, aby ho nastavil.",
    ),
}


def unit(value):
    return {"stringUnit": {"state": "translated", "value": value}}


def main():
    catalog = {"sourceLanguage": "en", "strings": {}, "version": "1.0"}
    for key in sorted(STRINGS, key=str.lower):
        cs, sk = STRINGS[key]
        catalog["strings"][key] = {"localizations": {"cs": unit(cs), "sk": unit(sk)}}
    path = os.path.join(ROOT, "Shared", "Localizable.xcstrings")
    with open(path, "w", encoding="utf-8") as f:
        json.dump(catalog, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print(f"{len(STRINGS)} texts → {path}")


if __name__ == "__main__":
    main()
