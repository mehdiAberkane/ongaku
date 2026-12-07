"""Bibliothèque de musique de test pour l'émulateur Android.

Génère de courts morceaux FLAC (une note douce, sans aucune musique protégée) avec leurs tags
(titre, artiste, album, artiste de l'album, année, genre, piste, disque). Le jeu couvre les albums,
un artiste avec « feat. », un album à deux disques, plusieurs genres dans un tag, les années, les
sous-dossiers et un morceau sans tags.

Python 3 seul, sans rien à installer : le FLAC est écrit à la main, sans compression (blocs
« verbatim »), ce que tout lecteur FLAC sait lire. Usage :

    python tools/test-music.py <dossier de sortie>

Pour mesurer les performances, « --bulk 10000 » écrit à la place autant de morceaux muets de
quelques kilooctets, répartis en artistes, albums, genres et années, sous « bulk/ ».

Puis, pour l'émulateur : adb -s emulator-5554 push <dossier de sortie>/. /sdcard/Music/
"""

import argparse
import math
import os
import struct

# dossier, fichier, titre, artiste, album, artiste de l'album, année, genre, piste, disque
TRACKS = [
    ("Rock", "01 Aube.flac", "Aube", "Les Essais", "Premier Jour", "Les Essais", 1994, "Rock", 1, 1),
    ("Rock", "02 Midi.flac", "Midi", "Les Essais", "Premier Jour", "Les Essais", 1994, "Rock", 2, 1),
    ("Rock", "03 Crepuscule.flac", "Crépuscule", "Les Essais feat. Invité", "Premier Jour", "Les Essais", 1994, "Rock; Pop", 3, 1),
    ("Rock/Live", "01 Concert.flac", "Concert", "Les Essais", "En Direct", "Les Essais", 2005, "Rock", 1, 1),
    ("Jazz", "01 Nuit.flac", "Nuit", "Trio Témoin", "Double Album", "Trio Témoin", 2015, "Jazz", 1, 1),
    ("Jazz", "02 Pluie.flac", "Pluie", "Trio Témoin", "Double Album", "Trio Témoin", 2015, "Jazz", 2, 1),
    ("Jazz", "03 Matin.flac", "Matin", "Trio Témoin", "Double Album", "Trio Témoin", 2015, "Jazz", 1, 2),
    ("Electro", "Signal.flac", "Signal", "Onde Courte", "Fréquences", "Onde Courte", 2023, "Électro", 1, 1),
    ("Electro", "Bruit Blanc.flac", "Bruit blanc", "Onde Courte", "Fréquences", "Onde Courte", 2023, "Électro", 2, 1),
    ("Divers", "Sans tags.flac", None, None, None, None, 0, None, 0, 0),
]

# Paroles : synchronisées dans les tags d'un morceau, et dans un fichier .lrc posé à côté d'un autre.
TAG_LYRICS = {
    "03 Matin.flac": "[00:02.00]Le matin se lève\n[00:08.00]Sur la ville encore endormie\n[00:15.00]Une note, puis une autre\n[00:25.00]Et le jour commence",
}
LRC_FILES = {
    ("Rock", "02 Midi.lrc"): "[ti:Midi]\n[ar:Les Essais]\n[00:01.00]Il est midi\n[00:06.00]Le soleil au plus haut\n[00:12.00]Pas une ombre\n[00:20.00]Juste la note qui tient",
}

SECONDS = 40          # assez pour qu'une écoute compte (30 s) et pour tester le fondu enchaîné
RATE = 22050          # largement assez pour une note ; fichiers deux fois plus petits
BLOCK = 4096          # échantillons par trame FLAC
VOLUME = 0.15         # note douce : pas de bruit fort dans les écouteurs


# Normalisation du volume (ReplayGain) : gain de piste et d'album, pour essayer ces étiquettes.
REPLAY_GAIN = {
    "01 Aube.flac": ("-8.50 dB", "-6.00 dB"),
    "02 Midi.flac": ("-3.00 dB", "-6.00 dB"),
    "03 Crepuscule.flac": ("+2.50 dB", "-6.00 dB"),
}


def samples(frequency):
    total = SECONDS * RATE
    for i in range(total):
        # Montée et descente d'une demi-seconde : pas de clic au début ni à la fin.
        fade = min(1.0, i / (RATE / 2), (total - i) / (RATE / 2))
        yield int(VOLUME * fade * 32767 * math.sin(2 * math.pi * frequency * i / RATE))


def crc8(data):
    crc = 0
    for byte in data:
        crc ^= byte
        for _ in range(8):
            crc = ((crc << 1) ^ 0x07) & 0xFF if crc & 0x80 else (crc << 1) & 0xFF
    return crc


def crc16(data):
    crc = 0
    for byte in data:
        crc ^= byte << 8
        for _ in range(8):
            crc = ((crc << 1) ^ 0x8005) & 0xFFFF if crc & 0x8000 else (crc << 1) & 0xFFFF
    return crc


def utf8_number(value):
    """Numéro de trame en « UTF-8 étendu », comme le veut l'en-tête FLAC."""
    if value < 0x80:
        return bytes([value])
    encoded = []
    while True:
        encoded.insert(0, 0x80 | (value & 0x3F))
        value >>= 6
        if value < (0x40 >> len(encoded)):
            break
    lead = (0xFF00 >> (len(encoded) + 1)) & 0xFF
    return bytes([lead | value] + encoded)


def frame(number, block):
    """Une trame mono 16 bits, sous-trame « verbatim » (échantillons tels quels)."""
    size = len(block)
    # Taille de bloc 0b0111 : sur 16 bits à la fin de l'en-tête ; fréquence 0b0000 : celle de
    # STREAMINFO ; canaux 0b0000 : mono ; échantillons 0b100 : 16 bits.
    header = bytes([0xFF, 0xF8, 0x70, 0x08]) + utf8_number(number) + struct.pack(">H", size - 1)
    header += bytes([crc8(header)])
    body = bytes([0x02]) + b"".join(struct.pack(">h", sample) for sample in block)
    data = header + body
    return data + struct.pack(">H", crc16(data))


def vorbis_comment(tags):
    vendor = b"ongaku test-music"
    entries = [("%s=%s" % (key, value)).encode("utf-8") for key, value in tags if value]
    block = struct.pack("<I", len(vendor)) + vendor + struct.pack("<I", len(entries))
    for entry in entries:
        block += struct.pack("<I", len(entry)) + entry
    return block


def write_flac(path, frequency, tags):
    pcm = list(samples(frequency))
    frames = [frame(n, pcm[i:i + BLOCK]) for n, i in enumerate(range(0, len(pcm), BLOCK))]
    smallest = min(len(f) for f in frames)
    largest = max(len(f) for f in frames)
    # STREAMINFO : blocs min/max, trames min/max, fréquence (20 bits), canaux-1 (3), bits-1 (5),
    # nombre d'échantillons (36), empreinte MD5 laissée à zéro (« inconnue », admis par la norme).
    info = struct.pack(">HH", BLOCK, BLOCK) + smallest.to_bytes(3, "big") + largest.to_bytes(3, "big")
    packed = (RATE << 44) | (0 << 41) | (15 << 36) | len(pcm)
    info += packed.to_bytes(8, "big") + bytes(16)
    comment = vorbis_comment(tags)
    with open(path, "wb") as out:
        out.write(b"fLaC")
        out.write(bytes([0x00]) + len(info).to_bytes(3, "big") + info)
        out.write(bytes([0x84]) + len(comment).to_bytes(3, "big") + comment)  # 0x80 : dernier bloc
        for data in frames:
            out.write(data)


def silent_frame(number, size):
    """Trame mono 16 bits d'une valeur constante (ici le silence) : quelques octets."""
    header = bytes([0xFF, 0xF8, 0x70, 0x08]) + utf8_number(number) + struct.pack(">H", size - 1)
    header += bytes([crc8(header)])
    data = header + bytes([0x00, 0x00, 0x00])
    return data + struct.pack(">H", crc16(data))


def write_bulk(output, count):
    """[count] morceaux de [SECONDS] secondes de silence : seuls les tags changent d'un fichier à l'autre."""
    total = SECONDS * RATE
    frames = [silent_frame(n, min(BLOCK, total - i)) for n, i in enumerate(range(0, total, BLOCK))]
    audio = b"".join(frames)
    info = struct.pack(">HH", BLOCK, BLOCK) + min(map(len, frames)).to_bytes(3, "big") + max(map(len, frames)).to_bytes(3, "big")
    info += ((RATE << 44) | (15 << 36) | total).to_bytes(8, "big") + bytes(16)
    head = b"fLaC" + bytes([0x00]) + len(info).to_bytes(3, "big") + info
    words = ["Aube", "Été", "Rivière", "Signal", "Nuit", "Étoile", "Route", "Océan", "Ombre", "Lumière", "Hiver", "Jardin"]
    genres = ["Rock", "Jazz", "Pop", "Électro", "Classique", "Rap", "Folk", "Rock; Pop"]
    for index in range(count):
        # Dix morceaux par album, trois albums par artiste.
        album = index // 10
        artist = "%s %s %d" % (words[album // 3 % 12], words[album // 36 % 12], album // 3)
        year = 1960 + album % 65
        title = "%s %s %d" % (words[index * 7 % 12], words[index * 5 // 12 % 12], index)
        comment = vorbis_comment([
            ("TITLE", title),
            ("ARTIST", artist),
            ("ALBUM", "%s %d" % (words[album * 11 % 12], album)),
            ("ALBUMARTIST", artist),
            ("YEAR", year),
            ("DATE", year),
            ("GENRE", genres[album % len(genres)]),
            ("TRACKNUMBER", index % 10 + 1),
        ])
        directory = os.path.join(output, "bulk", "%03d" % (album // 100))
        os.makedirs(directory, exist_ok=True)
        with open(os.path.join(directory, "%05d.flac" % index), "wb") as out:
            out.write(head + bytes([0x84]) + len(comment).to_bytes(3, "big") + comment + audio)
    print("%d morceaux dans %s" % (count, os.path.join(output, "bulk")))


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("output")
    parser.add_argument("--bulk", type=int, metavar="N", help="N morceaux muets, pour mesurer les performances")
    args = parser.parse_args()
    if args.bulk:
        write_bulk(args.output, args.bulk)
        return

    for index, (folder, name, title, artist, album, album_artist, year, genre, track, disc) in enumerate(TRACKS):
        directory = os.path.join(args.output, folder)
        os.makedirs(directory, exist_ok=True)
        tags = [
            ("TITLE", title),
            ("ARTIST", artist),
            ("ALBUM", album),
            ("ALBUMARTIST", album_artist),
            # Android lit l'année dans YEAR ; DATE est le nom habituel des autres lecteurs.
            ("YEAR", year or None),
            ("DATE", year or None),
            ("GENRE", genre),
            ("TRACKNUMBER", track or None),
            ("DISCNUMBER", disc or None),
            ("LYRICS", TAG_LYRICS.get(name)),
        ]
        gains = REPLAY_GAIN.get(name)
        if gains:
            tags += [("REPLAYGAIN_TRACK_GAIN", gains[0]), ("REPLAYGAIN_ALBUM_GAIN", gains[1])]
        target = os.path.join(directory, name)
        # Une note différente par morceau, pour les reconnaître à l'oreille.
        write_flac(target, 220 * 2 ** (index / 12), tags)
        print(target)

    for (folder, name), text in LRC_FILES.items():
        target = os.path.join(args.output, folder, name)
        with open(target, "w", encoding="utf-8") as out:
            out.write(text + "\n")
        print(target)


if __name__ == "__main__":
    main()
