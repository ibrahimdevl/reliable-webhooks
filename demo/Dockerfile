FROM python:3.13-alpine

RUN addgroup -g 10001 receiver \
    && adduser -D -u 10001 -G receiver receiver

WORKDIR /receiver
COPY --chown=10001:10001 receiver.py /receiver/receiver.py

USER 10001:10001
EXPOSE 8090
ENTRYPOINT ["python", "/receiver/receiver.py"]
