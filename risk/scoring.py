"""Indicateur pédagogique d’exposition, indépendant de l’identité du client."""


def assess(exposure_bps: int, trading: bool) -> tuple[int, str]:
    if not 0 <= exposure_bps <= 10000:
        raise ValueError("Exposition attendue de 0 à 10000 points de base")
    score = min(100, (exposure_bps * 85 + 5000) // 10000 + (15 if trading else 0))
    return score, ("Élevé" if score >= 70 else "Modéré" if score >= 35 else "Faible")
