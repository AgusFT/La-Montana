// Si Next escucha en la IP de la red, la misma app también se puede abrir por loopback.
// El navegador del propietario usa ese origen local para las operaciones de Windows.
const net = require("node:net");
const destino = process.env.HOSTNAME;
if (net.isIPv4(destino) && destino !== "127.0.0.1") {
  const puerto = Number(process.env.PORT);
  net.createServer({allowHalfOpen: true}, cliente => {
    const web = net.connect({host: destino, port: puerto, allowHalfOpen: true});
    const cerrar = () => { cliente.destroy(); web.destroy(); };
    cliente.on("error", cerrar);
    web.on("error", cerrar);
    cliente.on("close", () => web.destroy());
    web.on("close", () => cliente.destroy());
    cliente.pipe(web).pipe(cliente);
  }).listen(puerto, "127.0.0.1");
}
