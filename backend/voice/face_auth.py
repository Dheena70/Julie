import argparse
import glob
import json
import os
import sys
import numpy as np
import cv2

try:
    cv2.setLogLevel(3)  # Errors only, suppress OpenCV backend INFO/WARN spam
except Exception:
    pass

_MODEL_CACHE = {}

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
BACKEND_DIR = os.path.dirname(BASE_DIR)
MODELS_DIR = os.path.join(BASE_DIR, "models")
YUNET_PATH = os.path.join(MODELS_DIR, "face_detection_yunet_2023mar.onnx")
SFACE_PATH = os.path.join(MODELS_DIR, "face_recognition_sface_2021dec.onnx")
EMBEDDINGS_PATH = os.path.join(BACKEND_DIR, "data", "private", "owner_face_embeddings.json")

DEFAULT_COSINE_THRESHOLD = 0.363


def enhance_low_light(img: np.ndarray) -> np.ndarray:
    """Apply mild CLAHE contrast normalization on L channel for dark/backlit webcam frames."""
    lab = cv2.cvtColor(img, cv2.COLOR_BGR2LAB)
    l_ch, a_ch, b_ch = cv2.split(lab)
    clahe = cv2.createCLAHE(clipLimit=2.5, tileGridSize=(8, 8))
    cl = clahe.apply(l_ch)
    merged = cv2.merge((cl, a_ch, b_ch))
    return cv2.cvtColor(merged, cv2.COLOR_LAB2BGR)


def resize_max_side(img: np.ndarray, max_side: int = 960) -> np.ndarray:
    h, w = img.shape[:2]
    longest = max(h, w)
    if longest <= max_side:
        return img
    scale = max_side / float(longest)
    return cv2.resize(img, (int(w * scale), int(h * scale)), interpolation=cv2.INTER_AREA)


def create_models(score_threshold: float = 0.60):
    if score_threshold in _MODEL_CACHE:
        return _MODEL_CACHE[score_threshold]
    if not os.path.exists(YUNET_PATH):
        raise FileNotFoundError(f"Missing YuNet model: {YUNET_PATH}")
    if not os.path.exists(SFACE_PATH):
        raise FileNotFoundError(f"Missing SFace model: {SFACE_PATH}")
    detector = cv2.FaceDetectorYN.create(
        YUNET_PATH, "", (320, 320),
        score_threshold=score_threshold, nms_threshold=0.3, top_k=5000
    )
    recognizer = cv2.FaceRecognizerSF.create(SFACE_PATH, "")
    _MODEL_CACHE[score_threshold] = (detector, recognizer)
    return detector, recognizer


def detect_faces_with_fallback(img: np.ndarray, detector):
    work = resize_max_side(img, 960)
    h, w = work.shape[:2]
    detector.setInputSize((w, h))
    _, faces = detector.detect(work)
    if faces is not None and len(faces) > 0:
        return work, faces, False
    # Retry with CLAHE enhancement for dark / backlit rooms
    enhanced = enhance_low_light(work)
    detector.setInputSize((w, h))
    _, faces = detector.detect(enhanced)
    return enhanced, faces, True


def extract_features(img: np.ndarray, detector, recognizer):
    """Returns list of (bbox_area, det_score, normalized_feature_128d)."""
    work, faces, enhanced_used = detect_faces_with_fallback(img, detector)
    if faces is None or len(faces) == 0:
        return [], enhanced_used

    results = []
    for face in faces:
        area = float(face[2] * face[3])
        score = float(face[-1])
        aligned = recognizer.alignCrop(work, face)
        feat = recognizer.feature(aligned)
        results.append((area, score, feat))

    # Sort largest face first
    results.sort(key=lambda x: x[0], reverse=True)
    return results, enhanced_used


def enroll_images(image_paths: list[str], out_path: str = EMBEDDINGS_PATH) -> int:
    detector, recognizer = create_models(score_threshold=0.60)
    expanded = []
    for p in image_paths:
        matches = sorted(glob.glob(p))
        expanded.extend(matches if matches else [p])
    entries = []
    for path in expanded:
        if not os.path.exists(path):
            print(f"[SKIP] Not found: {path}", file=sys.stderr)
            continue
        img = cv2.imread(path)
        if img is None:
            print(f"[SKIP] Unreadable image: {path}", file=sys.stderr)
            continue
        feats, enh = extract_features(img, detector, recognizer)
        if not feats:
            print(f"[WARN] No face detected in {path}", file=sys.stderr)
            continue
        area, det_score, feat = feats[0]
        entries.append({
            "source": os.path.basename(path),
            "det_score": round(det_score, 4),
            "enhanced": enh,
            "feature": feat.flatten().astype(float).tolist(),
        })
        print(f"[OK] Enrolled {os.path.basename(path)} (det={det_score:.3f}, enhanced={enh})")

    if not entries:
        raise RuntimeError("No faces could be enrolled.")

    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    payload = {
        "threshold": DEFAULT_COSINE_THRESHOLD,
        "count": len(entries),
        "embeddings": entries,
    }
    with open(out_path, "w", encoding="utf-8") as f:
        json.dump(payload, f)
    print(f"Saved {len(entries)} owner embeddings to {out_path}")
    return 0


def verify_image(image_path: str, embeddings_path: str = EMBEDDINGS_PATH, threshold: float | None = None):
    if not os.path.exists(embeddings_path):
        return {
            "match": False,
            "status": "NO_ENROLLED_OWNER",
            "score": 0.0,
            "faces": 0,
        }
    if not os.path.exists(image_path):
        return {
            "match": False,
            "status": "IMAGE_NOT_FOUND",
            "score": 0.0,
            "faces": 0,
        }

    img = cv2.imread(image_path)
    if img is None:
        return {
            "match": False,
            "status": "IMAGE_UNREADABLE",
            "score": 0.0,
            "faces": 0,
        }

    with open(embeddings_path, "r", encoding="utf-8") as f:
        data = json.load(f)

    thr = float(threshold if threshold is not None else data.get("threshold", DEFAULT_COSINE_THRESHOLD))
    ref_feats = [np.array(e["feature"], dtype=np.float32).reshape(1, -1) for e in data.get("embeddings", [])]
    if not ref_feats:
        return {
            "match": False,
            "status": "NO_ENROLLED_OWNER",
            "score": 0.0,
            "faces": 0,
        }

    detector, recognizer = create_models(score_threshold=0.55)
    work = resize_max_side(img, 960)
    h, w = work.shape[:2]
    detector.setInputSize((w, h))
    _, raw_faces = detector.detect(work)

    def eval_faces(frame, detected_faces):
        if detected_faces is None or len(detected_faces) == 0:
            return None
        feats = []
        for face in detected_faces:
            area = float(face[2] * face[3])
            score = float(face[-1])
            aligned = recognizer.alignCrop(frame, face)
            feat = recognizer.feature(aligned)
            feats.append((area, score, feat))
        feats.sort(key=lambda x: x[0], reverse=True)
        largest_area = feats[0][0]
        significant = [f for f in feats if f[0] >= 0.35 * largest_area]
        scores = []
        for _, _, cand_feat in significant:
            best = max(
                float(recognizer.match(cand_feat, ref, cv2.FaceRecognizerSF_FR_COSINE))
                for ref in ref_feats
            )
            scores.append(best)
        return scores

    enhanced_used = False
    face_scores = eval_faces(work, raw_faces)

    # If no face found OR low score in raw lighting, also evaluate CLAHE contrast-normalized frame
    if face_scores is None or max(face_scores) < thr:
        enhanced = enhance_low_light(work)
        detector.setInputSize((w, h))
        _, enh_faces = detector.detect(enhanced)
        enh_scores = eval_faces(enhanced, enh_faces)
        if enh_scores is not None and (face_scores is None or max(enh_scores) > max(face_scores)):
            face_scores = enh_scores
            enhanced_used = True

    if face_scores is None:
        return {
            "match": False,
            "status": "NO_FACE",
            "score": 0.0,
            "faces": 0,
            "enhanced": enhanced_used,
        }

    primary_score = face_scores[0]
    min_significant_score = min(face_scores)

    # Require the primary face to match AND any other foreground person (>=35% area) to also not be a stranger.
    matched = (primary_score >= thr) and (min_significant_score >= thr)
    if not matched:
        status = "UNKNOWN_PERSON" if len(face_scores) == 1 else "INTRUDER_WITH_OTHER_PERSON"
    else:
        status = "OWNER_MATCH"

    return {
        "match": matched,
        "status": status,
        "score": round(primary_score, 4),
        "min_score": round(min_significant_score, 4),
        "threshold": thr,
        "faces": len(face_scores),
        "enhanced": enhanced_used,
    }


def main():
    parser = argparse.ArgumentParser(description="Julie Owner Face Enrollment & Verification")
    sub = parser.add_subparsers(dest="cmd", required=True)

    p_enroll = sub.add_parser("enroll", help="Enroll one or more owner reference photos")
    p_enroll.add_argument("images", nargs="+", help="Paths to owner photos")
    p_enroll.add_argument("--out", default=EMBEDDINGS_PATH)

    p_verify = sub.add_parser("verify", help="Verify whether a photo matches enrolled owner")
    p_verify.add_argument("image", help="Path to captured photo")
    p_verify.add_argument("--embeddings", default=EMBEDDINGS_PATH)
    p_verify.add_argument("--threshold", type=float, default=None)

    args = parser.parse_args()
    if args.cmd == "enroll":
        sys.exit(enroll_images(args.images, args.out))
    elif args.cmd == "verify":
        res = verify_image(args.image, args.embeddings, args.threshold)
        print(json.dumps(res))
        sys.exit(0 if res.get("match") else 2)


if __name__ == "__main__":
    main()
