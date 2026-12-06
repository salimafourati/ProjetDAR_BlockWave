FROM mambaorg/micromamba:2.3.2
USER root
WORKDIR /opt/blockwave
RUN chown -R $MAMBA_USER:$MAMBA_USER /opt/blockwave
USER $MAMBA_USER
RUN micromamba install -y -n base -c conda-forge python=3.11 "omniorbpy=4.3.*" "omniorb=4.3.*" && micromamba clean --all --yes
COPY --chown=$MAMBA_USER:$MAMBA_USER . .
ARG MAMBA_DOCKERFILE_ACTIVATE=1
RUN omniidl -bpython idl/Risk.idl && python -c "import BlockWave,BlockWave__POA"
ENV PYTHONUNBUFFERED=1
CMD ["python","server.py","-ORBendPoint","giop:tcp::2809","-ORBendPointPublish","giop:tcp:risk:2809"]
