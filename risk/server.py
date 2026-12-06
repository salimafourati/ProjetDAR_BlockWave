from omniORB import CORBA
import BlockWave
import BlockWave__POA
import sys
from scoring import assess


class RiskServant(BlockWave__POA.RiskService):
    def assess(self, exposureBps, trading):
        try:
            score, band = assess(exposureBps, trading)
        except ValueError:
            raise CORBA.BAD_PARAM()
        return BlockWave.Assessment(score, band)


if __name__ == "__main__":
    orb = CORBA.ORB_init(sys.argv, CORBA.ORB_ID)
    poa = orb.resolve_initial_references("omniINSPOA")
    poa.activate_object_with_id(b"BlockwaveRisk", RiskServant())
    poa._get_the_POAManager().activate()
    print("Servant BlockwaveRisk prêt (IIOP)", flush=True)
    orb.run()
