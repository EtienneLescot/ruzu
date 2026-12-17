FROM lscr.io/linuxserver/chrome:latest

ENV CUA_DRIVER_RS_HOME=/opt/cua-driver

# Install official CUA Driver (https://github.com/trycua/cua) into shared /opt/cua-driver
# so non-root runtime user `abc` (UID 1000) can execute /usr/local/bin/cua-driver.
RUN curl -fsSL https://cua.ai/driver/install.sh | bash -s -- \
    --bin-dir /usr/local/bin \
    --no-modify-path \
    --no-connect \
    --no-test \
    && chmod -R a+rX /opt/cua-driver \
    && cua-driver --help >/dev/null

RUN mkdir -p /run/cua /custom-cont-init.d \
    /etc/s6-overlay/s6-rc.d/svc-cua-driver/dependencies.d \
    /etc/s6-overlay/s6-rc.d/svc-chrome-status/dependencies.d \
    /etc/opt/chrome/policies/managed \
    && chown abc:abc /run/cua \
    && chmod 0755 /run/cua

COPY docker/browser-cua/dot-gpm-policy.json /etc/opt/chrome/policies/managed/dot-gpm-policy.json
COPY docker/browser-cua/99-clean-chrome-lock.sh /custom-cont-init.d/99-clean-chrome-lock
COPY docker/browser-cua/svc-cua-driver-run /etc/s6-overlay/s6-rc.d/svc-cua-driver/run
COPY docker/browser-cua/chrome-status-server.py /usr/local/bin/chrome-status-server.py
COPY docker/browser-cua/svc-chrome-status-run /etc/s6-overlay/s6-rc.d/svc-chrome-status/run

RUN sed -i 's/\r$//' /custom-cont-init.d/99-clean-chrome-lock /etc/s6-overlay/s6-rc.d/svc-cua-driver/run /etc/s6-overlay/s6-rc.d/svc-chrome-status/run /usr/local/bin/chrome-status-server.py \
    && sed -i '/--test-type/d' /usr/bin/wrapped-chrome \
    && sed -i 's|--user-data-dir$|--force-device-scale-factor=1.25 --lang=fr-FR --user-data-dir=/config/chrome-profile|' /usr/bin/wrapped-chrome \
    && sed -i 's|--user-data-dir \\|--force-device-scale-factor=1.25 --lang=fr-FR --user-data-dir=/config/chrome-profile \\|' /usr/bin/wrapped-chrome \
    && ln -sf /usr/bin/wrapped-chrome /usr/bin/wrapped-chromium \
    && chmod 0644 /etc/opt/chrome/policies/managed/dot-gpm-policy.json \
    && chmod 0755 /custom-cont-init.d/99-clean-chrome-lock /etc/s6-overlay/s6-rc.d/svc-cua-driver/run /etc/s6-overlay/s6-rc.d/svc-chrome-status/run /usr/local/bin/chrome-status-server.py \
    && printf 'longrun\n' > /etc/s6-overlay/s6-rc.d/svc-cua-driver/type \
    && printf 'longrun\n' > /etc/s6-overlay/s6-rc.d/svc-chrome-status/type \
    && touch /etc/s6-overlay/s6-rc.d/svc-cua-driver/dependencies.d/init-selkies-end \
    && touch /etc/s6-overlay/s6-rc.d/svc-chrome-status/dependencies.d/init-selkies-end \
    && touch /etc/s6-overlay/s6-rc.d/user/contents.d/svc-cua-driver \
    && touch /etc/s6-overlay/s6-rc.d/user/contents.d/svc-chrome-status
