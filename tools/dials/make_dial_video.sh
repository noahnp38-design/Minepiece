#!/bin/bash
# Monte les plans de DialVideoTest (lancé avec runClientGameTest, point d'entrée DialVideoTest) : titre par plan, ralenti x2 pour les Dials qui partent d'un coup,
# son de cloche (Tone Dial) aux instants où les notes sont jouées, carte de titre au début.
set -e
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
SRC="$ROOT/build/run/clientGameTest/dial_video"
OUT="$ROOT/build/dial_video_montage"
FONT=/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf
BELL="$HOME/.gradle/caches/fabric-loom/assets/objects/a1/a1e833dec61595dc79d0c672fcd7838579ca4b14"   # minecraft/sounds/note/bell.ogg
mkdir -p "$OUT"
rm -f "$OUT"/*.mp4 "$OUT"/list.txt
# plan|titre|vitesse (1 = temps réel, 2 = ralenti x2)
CLIPS=(
"01_breath_dial|Breath Dial : bourrasque|2"
"02_jet_dial|Jet Dial : ruée|2"
"02_jet_dial_1re_personne|Jet Dial : ruée (1re personne)|1"
"03_impact_dial|Impact Dial : encaisse les coups, puis les rend|2"
"04_reject_dial|Reject Dial : coup x5, contrecoup terrible|2"
"04_reject_dial_1re_personne|Reject Dial (1re personne)|1"
"05_flame_dial_charge|Flame Dial : il avale le feu (charge)|1"
"05_flame_dial|Flame Dial : lance-flammes|1"
"05_flame_dial_1re_personne|Flame Dial (1re personne)|1"
"06_axe_dial|Axe Dial : lame d'air|2"
"07_lamp_dial|Lamp Dial : lumière|1"
"08_tone_dial_1re_personne|Tone Dial : enregistre trois notes, puis les rejoue|1"
"09_milky_dial|Milky Dial : route de nuage|1"
"10_heat_dial|Heat Dial : fait fondre la glace, cuit la viande|1"
"11_eisen_dial|Eisen Dial : mur de nuage de fer|2"
)

# carte de titre
python3 - "$OUT/titre.png" "$ROOT" <<'PY'
import sys
from PIL import Image, ImageDraw, ImageFont
W, H = 1280, 720
im = Image.new('RGB', (W, H))
d = ImageDraw.Draw(im)
for y in range(H):
    t = y / H
    d.line([(0, y), (W, y)], fill=(int(24 + 60 * t), int(40 + 90 * t), int(80 + 120 * t)))
f1 = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', 64)
f2 = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', 30)


def centre(txt, y, f, col):
    w = d.textlength(txt, font=f)
    d.text(((W - w) / 2 + 3, y + 3), txt, font=f, fill=(0, 0, 0))
    d.text(((W - w) / 2, y), txt, font=f, fill=col)


centre('Les Dials de Skypiea', 150, f1, (255, 255, 255))
centre('Minepiece', 236, f2, (200, 225, 255))
icons = ['dial_vide', 'breath_dial', 'jet_dial', 'impact_dial', 'reject_dial', 'flame_dial', 'axe_dial', 'lamp_dial',
         'tone_dial', 'milky_dial', 'heat_dial', 'eisen_dial']
base = sys.argv[2] + '/src/client/resources/assets/minepiece/textures/item/'
s = 88
x0 = (W - len(icons) * (s + 8)) // 2
for i, n in enumerate(icons):
    ic = Image.open(base + n + '.png').convert('RGBA').resize((s, s), Image.NEAREST)
    im.paste(ic, (x0 + i * (s + 8), 340), ic)
centre('Accroupi + clic droit maintenu : le Dial se charge', 490, f2, (235, 240, 255))
centre("Clic droit : il relâche ce qu'il contient", 535, f2, (235, 240, 255))
im.save(sys.argv[1])
PY
ffmpeg -y -loglevel error -loop 1 -framerate 40 -t 3.5 -i "$OUT/titre.png" -f lavfi -t 3.5 -i anullsrc=r=44100:cl=stereo \
	-vf "fade=in:0:12,fade=out:st=3.1:d=0.4" -c:v libx264 -pix_fmt yuv420p -r 40 -crf 22 -c:a aac -b:a 128k -shortest "$OUT/00_titre.mp4"
echo "file '$OUT/00_titre.mp4'" >> "$OUT/list.txt"

for c in "${CLIPS[@]}"; do
	IFS='|' read -r d t sp <<< "$c"
	[ -d "$SRC/$d" ] || continue
	n=$(ls "$SRC/$d" | wc -l)
	fr=$((40 / sp))
	dur=$(python3 -c "print($n / $fr)")
	label="$t"
	[ "$sp" = 2 ] && label="$t (ralenti x2)"
	printf '%s' "$label" > "$OUT/$d.txt"
	VF="drawtext=fontfile=$FONT:textfile=$OUT/$d.txt:x=28:y=24:fontsize=34:fontcolor=white:borderw=3:bordercolor=black@0.85,fade=in:0:6,fade=out:st=$(python3 -c "print(max(0, $dur - 0.2))"):d=0.2"
	if [ "$d" = 08_tone_dial_1re_personne ]; then
		# notes (en ticks) : enregistrement 6, 15, 24 ; rejeu 45, 54, 63 (cloche, notes 6, 10 et 13 du bloc musical)
		A=""
		i=0
		for at in 6:0.707 15:0.891 24:1.059 45:0.707 54:0.891 63:1.059; do
			tk=${at%%:*}
			p=${at##*:}
			ms=$((tk * 50))
			A="$A[$((i + 1)):a]asetrate=44100*$p,aresample=44100,adelay=${ms}|${ms},volume=0.9[a$i];"
			i=$((i + 1))
		done
		ffmpeg -y -loglevel error -framerate $fr -i "$SRC/$d/f%05d.png" -i "$BELL" -i "$BELL" -i "$BELL" -i "$BELL" -i "$BELL" -i "$BELL" \
			-filter_complex "[0:v]$VF[v];${A}[a0][a1][a2][a3][a4][a5]amix=inputs=6:normalize=0,aformat=channel_layouts=stereo,apad,atrim=0:$dur[a]" \
			-map "[v]" -map "[a]" -c:v libx264 -pix_fmt yuv420p -r 40 -crf 22 -c:a aac -b:a 128k -ar 44100 "$OUT/$d.mp4"
	else
		ffmpeg -y -loglevel error -framerate $fr -i "$SRC/$d/f%05d.png" -f lavfi -i anullsrc=r=44100:cl=stereo \
			-vf "$VF" -c:v libx264 -pix_fmt yuv420p -r 40 -crf 22 -c:a aac -b:a 128k -shortest "$OUT/$d.mp4"
	fi
	echo "file '$OUT/$d.mp4'" >> "$OUT/list.txt"
	echo "$d : $n images, ${dur}s"
done
ffmpeg -y -loglevel error -f concat -safe 0 -i "$OUT/list.txt" -c:v libx264 -pix_fmt yuv420p -r 40 -crf 24 -c:a aac -b:a 128k "$OUT/dials_effets.mp4"
ls -la "$OUT"/dials_effets.mp4
ffprobe -v error -show_entries format=duration -of csv=p=0 "$OUT/dials_effets.mp4"
