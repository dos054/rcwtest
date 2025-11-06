import sys
import json
import torch
from transformers import CLIPProcessor, CLIPModel
from PIL import Image
import numpy as np

try:
    model_name = "openai/clip-vit-base-patch32"
    device = "cuda" if torch.cuda.is_available() else "cpu"
    model = CLIPModel.from_pretrained(model_name).to(device)
    processor = CLIPProcessor.from_pretrained(model_name)

    mode = sys.argv[1]  # 'image' or 'text'
    input_data = sys.argv[2]

    if mode == 'image':
        image = Image.open(input_data)
        inputs = processor(images=image, return_tensors="pt").to(device)
        with torch.no_grad():
            features = model.get_image_features(**inputs)
    else:
        inputs = processor(text=input_data, return_tensors="pt", padding=True).to(device)
        with torch.no_grad():
            features = model.get_text_features(**inputs)

    features = features / features.norm(dim=-1, keepdim=True)
    vector = features.cpu().numpy().flatten().tolist()

    print(json.dumps(vector))
except Exception as e:
    print(f"ERROR: {str(e)}", file=sys.stderr)
    sys.exit(1)