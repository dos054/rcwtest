import sys
from rembg import remove
from PIL import Image

try:
    input_path = sys.argv[1]
    output_path = sys.argv[2]

    input_image = Image.open(input_path)
    output_image = remove(input_image)
    output_image.save(output_path, 'PNG')
    print("SUCCESS")
except Exception as e:
    print(f"ERROR: {str(e)}", file=sys.stderr)
    sys.exit(1)