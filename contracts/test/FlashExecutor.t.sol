// SPDX-License-Identifier: MIT
pragma solidity ^0.8.24;

import "../src/FlashExecutor.sol";

interface Vm {
    function envOr(string calldata name, string calldata defaultValue) external view returns (string memory);
    function envOr(string calldata name, uint256 defaultValue) external view returns (uint256);
    function createSelectFork(string calldata urlOrAlias, uint256 blockNumber) external returns (uint256);
    function createSelectFork(string calldata urlOrAlias) external returns (uint256);
    function prank(address msgSender) external;
    function expectRevert(bytes4 revertSelector) external;
    function expectRevert(bytes calldata revertData) external;
    function deal(address who, uint256 newBalance) external;
}

interface ISwapRouter02 {
    struct ExactInputSingleParams {
        address tokenIn;
        address tokenOut;
        uint24 fee;
        address recipient;
        uint256 amountIn;
        uint256 amountOutMinimum;
        uint160 sqrtPriceLimitX96;
    }
    struct ExactOutputSingleParams {
        address tokenIn;
        address tokenOut;
        uint24 fee;
        address recipient;
        uint256 amountOut;
        uint256 amountInMaximum;
        uint160 sqrtPriceLimitX96;
    }
    function exactInputSingle(ExactInputSingleParams calldata params) external payable returns (uint256 amountOut);
    function exactOutputSingle(ExactOutputSingleParams calldata params) external payable returns (uint256 amountIn);
    struct ExactInputParams {
        bytes path;
        address recipient;
        uint256 amountIn;
        uint256 amountOutMinimum;
    }
    function exactInput(ExactInputParams calldata params) external payable returns (uint256 amountOut);
}

interface IQuoterV2 {
    struct QuoteExactInputSingleParams {
        address tokenIn;
        address tokenOut;
        uint256 amountIn;
        uint24 fee;
        uint160 sqrtPriceLimitX96;
    }
    function quoteExactInputSingle(QuoteExactInputSingleParams memory params)
        external
        returns (uint256 amountOut, uint160 sqrtPriceX96After, uint32 initializedTicksCrossed, uint256 gasEstimate);
}

interface IWETH {
    function deposit() external payable;
    function balanceOf(address) external view returns (uint256);
}

contract MockERC20 {
    string public name = "Mock";
    string public symbol = "MOCK";
    uint8 public decimals = 18;
    mapping(address => uint256) public balanceOf;
    mapping(address => mapping(address => uint256)) public allowance;

    function mint(address to, uint256 amount) external {
        balanceOf[to] += amount;
    }

    function transfer(address to, uint256 amount) external returns (bool) {
        require(balanceOf[msg.sender] >= amount, "balance");
        balanceOf[msg.sender] -= amount;
        balanceOf[to] += amount;
        return true;
    }

    function approve(address spender, uint256 amount) external returns (bool) {
        allowance[msg.sender][spender] = amount;
        return true;
    }

    function transferFrom(address from, address to, uint256 amount) external returns (bool) {
        require(allowance[from][msg.sender] >= amount, "allowance");
        allowance[from][msg.sender] -= amount;
        balanceOf[from] -= amount;
        balanceOf[to] += amount;
        return true;
    }
}

/// @dev Minimal Uniswap v4 PoolManager stand-in that exercises the real unlock/take/sync/settle callback flow.
contract MockPoolManager {
    mapping(address => uint256) public currencyBalance;
    mapping(address => uint256) public callbacks;

    function fund(address currency, uint256 amount) external {
        MockERC20(currency).transferFrom(msg.sender, address(this), amount);
        currencyBalance[currency] += amount;
    }

    function unlock(bytes calldata data) external returns (bytes memory) {
        callbacks[msg.sender] += 1;
        bytes memory result = FlashExecutor(payable(msg.sender)).unlockCallback(data);
        return result;
    }

    function take(address currency, address to, uint256 amount) external {
        require(currencyBalance[currency] >= amount, "pool balance");
        currencyBalance[currency] -= amount;
        MockERC20(currency).transfer(to, amount);
    }

    function sync(address currency) external view {
        currency; // delta tracking not needed for this minimal callback harness
    }

    function settle() external pure returns (uint256) {
        return 0;
    }
}

/// @dev Minimal router/spender: pulls `amount` from the executor through its allowance, then returns `returnAmount`.
contract MockSpender {
    function spend(address token, address from, uint256 amount, uint256 returnAmount) external {
        MockERC20(token).transferFrom(from, address(this), amount);
        MockERC20(token).transfer(from, returnAmount);
    }
}

/// @dev Minimal Aave-compatible lender that pulls repayment back to itself, to test the Aave callback path locally.
contract MockAavePool {
    function flashLoanSimple(address payable receiver, address asset, uint256 amount, bytes calldata params, uint16) external {
        MockERC20(asset).transfer(receiver, amount);
        FlashExecutor(receiver).executeOperation(asset, amount, 0, receiver, params);
        MockERC20(asset).transferFrom(receiver, address(this), amount);
    }
}

/// @dev Minimal Uniswap v2 pair stand-in: sends `amount` out, calls uniswapV2Call, pulls the
///      UniswapV2 repayment (amount * 1000 / 997 + 1) back from the executor.
contract MockUniV2Pair {
    address public token0;
    address public token1;

    constructor(address t0, address t1) {
        token0 = t0;
        token1 = t1;
    }

    function fund(address token, uint256 amount) external {
        MockERC20(token).transferFrom(msg.sender, address(this), amount);
    }

    function swap(uint256 amount0Out, uint256 amount1Out, address to, bytes calldata data) external {
        require(amount0Out == 0 || amount1Out == 0, "only one out");
        address outToken = amount0Out > 0 ? token0 : token1;
        uint256 amount = amount0Out > 0 ? amount0Out : amount1Out;
        MockERC20(outToken).transfer(to, amount);
        uint256 balanceBefore = MockERC20(outToken).balanceOf(address(this));
        FlashExecutor(payable(to)).uniswapV2Call(msg.sender, amount0Out, amount1Out, data);
        // UniswapV2Pair.swap checks the repaid balance directly (no pull).
        uint256 repayment = (amount * 1000) / 997 + 1;
        require(MockERC20(outToken).balanceOf(address(this)) >= balanceBefore + repayment, "repay");
    }
}

/// @dev Minimal Uniswap v3 pool stand-in: sends `amount` out, calls uniswapV3FlashCallback with
///      fee = ceil(amount * feePips / 1e6), pulls amount + fee back from the executor.
contract MockUniV3Pool {
    address public token0;
    address public token1;
    uint24 public feePips;

    constructor(address t0, address t1, uint24 fee_) {
        token0 = t0;
        token1 = t1;
        feePips = fee_;
    }

    function fund(address token, uint256 amount) external {
        MockERC20(token).transferFrom(msg.sender, address(this), amount);
    }

    function flash(address recipient, uint256 amount0, uint256 amount1, bytes calldata data) external {
        require(amount0 == 0 || amount1 == 0, "only one out");
        address outToken = amount0 > 0 ? token0 : token1;
        uint256 amount = amount0 > 0 ? amount0 : amount1;
        uint256 fee = (amount * uint256(feePips) + 999_999) / 1_000_000;
        MockERC20(outToken).transfer(recipient, amount);
        uint256 balanceBefore = MockERC20(outToken).balanceOf(address(this));
        FlashExecutor(payable(recipient)).uniswapV3FlashCallback(amount0 > 0 ? fee : 0, amount1 > 0 ? fee : 0, data);
        // UniswapV3Pool.flash checks the repaid balance directly (no pull).
        require(MockERC20(outToken).balanceOf(address(this)) >= balanceBefore + amount + fee, "repay");
    }
}

/// @dev Minimal ERC-3156 lender stand-in: sends `amount`, calls onFlashLoan, then pulls amount+fee.
contract MockERC3156Lender {
    uint256 public fee;

    constructor(uint256 fee_) {
        fee = fee_;
    }

    function fund(address token, uint256 amount) external {
        MockERC20(token).transferFrom(msg.sender, address(this), amount);
    }

    function flashLoan(address receiver, address token, uint256 amount, bytes calldata data) external returns (bool) {
        MockERC20(token).transfer(receiver, amount);
        bytes32 ret = FlashExecutor(payable(receiver)).onFlashLoan(receiver, token, amount, fee, data);
        require(ret == keccak256("ERC3156FlashBorrower.onFlashLoan"), "bad callback return");
        require(MockERC20(token).transferFrom(receiver, address(this), amount + fee), "repay");
        return true;
    }
}

/// @notice Local + pinned-fork test suite for FlashExecutor.sol (no external submodules).
contract FlashExecutorTest {
    Vm internal constant vm = Vm(address(uint160(uint256(keccak256("hevm cheat code")))));

    // Official mainnet lender addresses (live-verified 2026-12-28, see ADDRESSES.md)
    address internal constant BALANCER_V2 = 0xBA12222222228d8Ba445958a75a0704d566BF2C8;
    address internal constant MORPHO_BLUE = 0xBBBBBbbBBb9cC5e90e3b3Af64bdAF62C37EEFFCb;
    address internal constant AAVE_ETH = 0x87870Bca3F3fD6335C3F4ce8392D69350B4fA4E2;
    address internal constant SPARK_ETH = 0xC13e21B648A5Ee794902342038FF3aDAB66BE987;
    address internal constant AAVE_BASE = 0xA238Dd80C259a72e81d7e4664a9801593F98d1c5;
    address internal constant AAVE_ARB = 0x794a61358D6845594F94dc1DB02A252b5b4814aD;

    address internal constant WETH_ETH = 0xC02aaA39b223FE8D0A0e5C4F27eAD9083C756Cc2;
    address internal constant WETH_BASE = 0x4200000000000000000000000000000000000006;
    address internal constant WETH_ARB = 0x82aF49447D8a07e3bd95BD0d56f35241523fBab1;
    address internal constant USDC_ETH = 0xA0b86991c6218b36c1d19D4a2e9Eb0cE3606eB48;
    address internal constant SWAP_ROUTER02 = 0x68b3465833fb72A70ecDF485E0e4C7bD8665Fc45;
    address internal constant RH_POOL_MANAGER = 0x8366a39CC670B4001A1121B8F6A443A643e40951;
    // A2 fork-test route constants (verified live on both chains: all three pools exist with liquidity).
    address internal constant QUOTER_V2_ETH = 0x61fFE014bA17989E743c5F6cB21bF9697530B21e;
    address internal constant USDT_ETH = 0xdAC17F958D2ee523a2206206994597C13D831ec7;
    address internal constant DAI_ETH = 0x6B175474E89094C44Da98b954EedeAC495271d0F;
    address internal constant SWAP_ROUTER02_BASE = 0x2626664c2603336E57B271c5C0b26F421741e481;
    address internal constant QUOTER_V2_BASE = 0x3d4e44Eb1374240CE5F1B871ab261CD16335B76a;
    address internal constant USDC_BASE = 0x833589fCD6eDb6E08f4c7C32D4f71b54bdA02913;
    address internal constant USDT_BASE = 0xfde4C96c8593536E31F229EA8f37b2ADa2699bb2;
    address internal constant USDC_ARB = 0xaf88d065e77c8cC2239327C5EDb3A432268e5831;
    address internal constant USDT_ARB = 0xFd086bC7CD5C481DCC9C85ebE478A1C0b69FCbb9;
    address internal constant QUOTER_V2_ARB = 0x61fFE014bA17989E743c5F6cB21bF9697530B21e;

    /// Forks to the block pinned by CI env (ETH_FORK_BLOCK, ...). Falls back to the latest block locally.
    function _fork(string memory urlEnv, string memory defaultUrl, string memory blockEnv) internal {
        string memory url = vm.envOr(urlEnv, defaultUrl);
        uint256 blockNo = vm.envOr(blockEnv, uint256(0));
        if (blockNo == 0) {
            vm.createSelectFork(url);
        } else {
            vm.createSelectFork(url, blockNo);
        }
    }

    // ---------- Local security tests ----------
    function testConstructorOwnerAndAllowlist() public {
        address[] memory allow = new address[](2);
        allow[0] = address(0x1111);
        allow[1] = address(0x2222);
        FlashExecutor ex = new FlashExecutor(allow);
        require(ex.owner() == address(this), "owner mismatch");
        require(ex.allowedTargets(address(0x1111)), "initial target 1 missing");
        require(ex.allowedTargets(address(0x2222)), "initial target 2 missing");
        require(!ex.allowedTargets(address(0x3333)), "unexpected target");

        ex.setAllowedTarget(address(0x3333), true);
        require(ex.allowedTargets(address(0x3333)), "setAllowedTarget failed");
    }

    function testNonOwnerRunAndCallbacksRejected() public {
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.NotOwner.selector);
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ETH, 1 ether, steps, 0);

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.executeOperation(WETH_ETH, 1, 0, address(ex), "");

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        address[] memory t = new address[](0);
        uint256[] memory a = new uint256[](0);
        ex.receiveFlashLoan(t, a, a, "");

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.onMorphoFlashLoan(1, "");

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.unlockCallback("");
    }

    function testWrongLenderAndInitiatorRejected() public {
        MockERC20 token = new MockERC20();
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        // Wrong-caller callback while a real flash is not active
        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.executeOperation(address(token), 1, 0, address(ex), abi.encode(address(token), uint256(1), steps));
    }

    function testNonAllowlistedTargetRejected() public {
        MockERC20 token = new MockERC20();
        MockAavePool pool = new MockAavePool();
        token.mint(address(pool), 10 ether);
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](1);
        steps[0] = FlashExecutor.Step({
            target: address(0xDEAD),
            approveToken: address(0),
            approveSpender: address(0),
            approveAmount: 0,
            useFullBalance: false,
            amountOffset: 0,
            data: ""
        });
        vm.expectRevert(abi.encodeWithSelector(FlashExecutor.TargetNotAllowed.selector, address(0xDEAD)));
        ex.run(address(pool), FlashExecutor.LenderKind.AAVE_V3, address(token), 1 ether, steps, 0);
    }

    function testSweepAndWithdrawOwnerOnly() public {
        FlashExecutor ex = new FlashExecutor(new address[](0));
        vm.deal(address(ex), 1 ether);

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.NotOwner.selector);
        ex.sweep(WETH_ETH, address(0xBAD));

        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.NotOwner.selector);
        ex.withdraw(payable(address(0xBAD)), 0.1 ether);
    }

    // ---------- W2.3: per-call exact approvals, reset to 0 after the call ----------
    function testPerCallApprovalsResetToZeroAfterRun() public {
        MockERC20 token = new MockERC20();
        MockAavePool pool = new MockAavePool();
        MockSpender spender = new MockSpender();
        token.mint(address(pool), 100 ether);
        token.mint(address(spender), 10 ether); // spender returns the borrowed amount + profit to the executor
        address[] memory allow = new address[](1);
        allow[0] = address(spender);
        FlashExecutor ex = new FlashExecutor(allow);
        require(ex.executorVersion() == 4, "executorVersion must be 4");

        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](1);
        steps[0] = FlashExecutor.Step({
            target: address(spender),
            approveToken: address(token),
            approveSpender: address(spender),
            approveAmount: 10 ether,
            useFullBalance: false,
            amountOffset: 0,
            data: abi.encodeWithSignature("spend(address,address,uint256,uint256)", address(token), address(ex), 10 ether, 10.5 ether)
        });
        uint256 profit = ex.run(address(pool), FlashExecutor.LenderKind.AAVE_V3, address(token), 10 ether, steps, 0.5 ether);
        require(profit == 0.5 ether, "profit mismatch");
        // The exact approval was granted for the call and reset to 0 right after it.
        require(token.allowance(address(ex), address(spender)) == 0, "approval must be reset to 0 after the call");
        require(token.balanceOf(address(ex)) == 0, "executor must be empty after sweep");
    }

    // ---------- Local end-to-end: Aave callback path, profit + leftovers swept to the signer (owner) ----------
    function testLocalAaveCallbackSweepsAllToOwner() public {
        MockERC20 token = new MockERC20();
        MockAavePool pool = new MockAavePool();
        token.mint(address(pool), 100 ether);
        token.mint(address(this), 5 ether);

        // Target allowlisted atomically in the constructor.
        address[] memory allow = new address[](1);
        allow[0] = address(this);
        FlashExecutor ex = new FlashExecutor(allow);
        // Give the executor some pre-existing balance ("leftover") to prove it is swept too.
        token.mint(address(ex), 1 ether);

        // Step: call this test contract, which mints 0.5 extra token to the executor (the "profit").
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](1);
        steps[0] = FlashExecutor.Step({
            target: address(this),
            approveToken: address(0),
            approveSpender: address(0),
            approveAmount: 0,
            useFullBalance: false,
            amountOffset: 0,
            data: abi.encodeWithSignature("earn(address,uint256)", address(token), 0.5 ether)
        });

        uint256 ownerBefore = token.balanceOf(address(this));
        uint256 profit = ex.run(address(pool), FlashExecutor.LenderKind.AAVE_V3, address(token), 10 ether, steps, 0.5 ether);
        require(profit == 0.5 ether, "profit mismatch");
        require(token.balanceOf(address(ex)) == 0, "executor must be empty after sweep");
        // Owner (the signer/deployer) received profit + leftover.
        require(token.balanceOf(address(this)) == ownerBefore + 1.5 ether, "owner must receive profit and leftovers");
    }

    function earn(address token, uint256 amount) external {
        MockERC20(token).mint(msg.sender, amount);
    }

    // ---------- Local end-to-end: Uniswap v4 PoolManager unlockCallback path (Robinhood uses the same flow) ----------
    function testLocalUniswapV4UnlockCallbackPath() public {
        MockERC20 token = new MockERC20();
        MockPoolManager pm = new MockPoolManager();
        token.mint(address(this), 50 ether);
        token.approve(address(pm), 20 ether);
        pm.fund(address(token), 20 ether);

        address[] memory allow = new address[](1);
        allow[0] = address(this);
        FlashExecutor ex = new FlashExecutor(allow);

        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](1);
        steps[0] = FlashExecutor.Step({
            target: address(this),
            approveToken: address(0),
            approveSpender: address(0),
            approveAmount: 0,
            useFullBalance: false,
            amountOffset: 0,
            data: abi.encodeWithSignature("earn(address,uint256)", address(token), 0.25 ether)
        });

        uint256 ownerBefore = token.balanceOf(address(this));
        uint256 profit = ex.run(address(pm), FlashExecutor.LenderKind.UNIV4_POOL_MANAGER, address(token), 5 ether, steps, 0.25 ether);
        require(profit == 0.25 ether, "unlock profit mismatch");
        require(pm.callbacks(address(ex)) == 1, "unlockCallback not called");
        require(token.balanceOf(address(ex)) == 0, "executor must be empty after sweep");
        require(token.balanceOf(address(pm)) == 20 ether, "pool repaid");
        require(token.balanceOf(address(this)) == ownerBefore + 0.25 ether, "profit goes to owner");
    }

    // ---------- Helper: wrap ETH into WETH to cover fees (simulates a funded signer) ----------
    function _fundWethByDeposit(address weth, address to, uint256 amount) internal {
        vm.deal(address(this), amount);
        (bool ok, ) = weth.call{value: amount}(abi.encodeWithSignature("deposit()"));
        require(ok, "WETH deposit failed");
        require(IERC20(weth).transfer(to, amount), "WETH transfer failed");
    }

    // ---------- Ethereum Fork Tests ----------
    function testForkEthBalancerFlashZeroFeeAndMinProfitRevert() public {
        _fork("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK");
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);

        uint256 profit = ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ETH, 1 ether, steps, 0);
        require(profit == 0, "expected zero profit");

        vm.expectRevert(abi.encodeWithSelector(FlashExecutor.InsufficientProfit.selector, 0, 1));
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ETH, 1 ether, steps, 1);
    }

    /// @notice Deploy with the constructor allowlist in ONE transaction, then run a Balancer flash loan
    ///         that swaps WETH -> USDC -> WETH through the real Uniswap SwapRouter02.
    function testForkEthDeployAllowlistWithBalancerAndSwapRouter02() public {
        _fork("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK");
        require(SWAP_ROUTER02.code.length > 0, "SwapRouter02 bytecode missing");

        // Constructor allowlist: SwapRouter02 + WETH are allowed from deployment (no follow-up tx).
        address[] memory allow = new address[](2);
        allow[0] = SWAP_ROUTER02;
        allow[1] = WETH_ETH;
        FlashExecutor ex = new FlashExecutor(allow);
        require(ex.allowedTargets(SWAP_ROUTER02), "router must be allowlisted by constructor");
        require(ex.allowedTargets(WETH_ETH), "WETH must be allowlisted by constructor");

        // Fund the executor with a small WETH buffer to cover the round-trip pool fees.
        _fundWethByDeposit(WETH_ETH, address(ex), 0.05 ether);

        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](2);
        // Step 0: WETH -> USDC on the real 0.01% Uniswap v3 pool (approve WETH to the router for this step only).
        steps[0] = FlashExecutor.Step({
            target: SWAP_ROUTER02,
            approveToken: WETH_ETH,
            approveSpender: SWAP_ROUTER02,
            approveAmount: 1 ether,
            useFullBalance: false,
            amountOffset: 0,
            data: abi.encodeWithSelector(
                ISwapRouter02.exactInputSingle.selector,
                ISwapRouter02.ExactInputSingleParams({
                    tokenIn: WETH_ETH,
                    tokenOut: USDC_ETH,
                    fee: 100,
                    recipient: address(ex),
                    amountIn: 1 ether,
                    amountOutMinimum: 0,
                    sqrtPriceLimitX96: 0
                })
            )
        });
        // Step 1: exact-output USDC -> WETH on the same pool for 0.99 WETH (no off-chain quote needed).
        steps[1] = FlashExecutor.Step({
            target: SWAP_ROUTER02,
            approveToken: USDC_ETH,
            approveSpender: SWAP_ROUTER02,
            approveAmount: type(uint256).max,
            useFullBalance: false,
            amountOffset: 0,
            data: abi.encodeWithSelector(
                ISwapRouter02.exactOutputSingle.selector,
                ISwapRouter02.ExactOutputSingleParams({
                    tokenIn: USDC_ETH,
                    tokenOut: WETH_ETH,
                    fee: 100,
                    recipient: address(ex),
                    amountOut: 0.99 ether,
                    amountInMaximum: type(uint256).max,
                    sqrtPriceLimitX96: 0
                })
            )
        });

        uint256 ownerWethBefore = IERC20(WETH_ETH).balanceOf(address(this));
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ETH, 1 ether, steps, 0);

        // The Balancer loan is repaid by the callback and every leftover WETH is swept to the owner (signer).
        require(IERC20(WETH_ETH).balanceOf(address(ex)) == 0, "executor must be empty after sweep");
        uint256 ownerWethAfter = IERC20(WETH_ETH).balanceOf(address(this));
        require(ownerWethAfter > ownerWethBefore, "leftover WETH must be swept to the owner");
        // exactOutputSingle pulls only the USDC it needs, so the rest of the first leg stays as non-loan asset.
        // The owner sweeps that leftover USDC to the signer with a single owner-only sweep().
        require(IERC20(USDC_ETH).balanceOf(address(ex)) < 100_000_000, "unexpected USDC left in the executor");
        ex.sweep(USDC_ETH, address(this));
        require(IERC20(USDC_ETH).balanceOf(address(ex)) == 0, "sweep must empty non-loan leftovers");
        require(IERC20(USDC_ETH).balanceOf(address(this)) > 0, "swept USDC must land with the owner (signer)");
    }

    function testForkEthMorphoFlashZeroFeeAndStepAllowlist() public {
        _fork("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK");
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory empty = new FlashExecutor.Step[](0);
        ex.run(MORPHO_BLUE, FlashExecutor.LenderKind.MORPHO_BLUE, WETH_ETH, 1 ether, empty, 0);

        FlashExecutor.Step[] memory bad = new FlashExecutor.Step[](1);
        bad[0] = FlashExecutor.Step({
            target: address(0xDEAD),
            approveToken: address(0),
            approveSpender: address(0),
            approveAmount: 0,
            useFullBalance: false,
            amountOffset: 0,
            data: ""
        });
        vm.expectRevert(abi.encodeWithSelector(FlashExecutor.TargetNotAllowed.selector, address(0xDEAD)));
        ex.run(MORPHO_BLUE, FlashExecutor.LenderKind.MORPHO_BLUE, WETH_ETH, 1 ether, bad, 0);
    }

    function testForkEthSparkFlashZeroFee() public {
        _fork("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK");
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        ex.run(SPARK_ETH, FlashExecutor.LenderKind.AAVE_V3, WETH_ETH, 1 ether, steps, 0);
    }

    function testForkEthAaveV3FlashWithFundedFee() public {
        _fork("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK");
        FlashExecutor ex = new FlashExecutor(new address[](0));
        _fundWethByDeposit(WETH_ETH, address(ex), 0.001 ether);
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        ex.run(AAVE_ETH, FlashExecutor.LenderKind.AAVE_V3, WETH_ETH, 1 ether, steps, 0);
    }

    // ---------- Base Fork Tests ----------
    function testForkBaseBalancerAndMorphoFlash() public {
        _fork("BASE_RPC_URL", "https://base-rpc.publicnode.com", "BASE_FORK_BLOCK");
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_BASE, 1 ether, steps, 0);
        ex.run(MORPHO_BLUE, FlashExecutor.LenderKind.MORPHO_BLUE, WETH_BASE, 1 ether, steps, 0);
    }

    function testForkBaseAaveV3FlashWithFundedFee() public {
        _fork("BASE_RPC_URL", "https://base-rpc.publicnode.com", "BASE_FORK_BLOCK");
        FlashExecutor ex = new FlashExecutor(new address[](0));
        _fundWethByDeposit(WETH_BASE, address(ex), 0.001 ether);
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        ex.run(AAVE_BASE, FlashExecutor.LenderKind.AAVE_V3, WETH_BASE, 1 ether, steps, 0);
    }

    // ---------- Arbitrum Fork Tests ----------
    function testForkArbBalancerAndAaveV3FlashWithFundedFee() public {
        _fork("ARB_RPC_URL", "https://arb1.arbitrum.io/rpc", "ARB_FORK_BLOCK");
        FlashExecutor ex = new FlashExecutor(new address[](0));
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ARB, 1 ether, steps, 0);

        _fundWethByDeposit(WETH_ARB, address(ex), 0.001 ether);
        ex.run(AAVE_ARB, FlashExecutor.LenderKind.AAVE_V3, WETH_ARB, 1 ether, steps, 0);
    }

    // ---------- Robinhood Chain (4663): real PoolManager code + constructor allowlist + callback guard ----------
    function testForkRobinhoodPoolManagerUnlockCallback() public {
        _fork("RH_RPC_URL", "https://rpc.mainnet.chain.robinhood.com", "RH_FORK_BLOCK");
        require(RH_POOL_MANAGER.code.length > 0, "RH PoolManager bytecode missing");

        // Deploy with the PoolManager allowlisted atomically in the constructor.
        address[] memory allow = new address[](1);
        allow[0] = RH_POOL_MANAGER;
        FlashExecutor ex = new FlashExecutor(allow);
        require(ex.owner() == address(this), "RH executor owner mismatch");
        require(ex.allowedTargets(RH_POOL_MANAGER), "PoolManager must be allowlisted by constructor");

        // Wrong caller cannot invoke the unlock callback.
        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.unlockCallback("");

        // Non-owner cannot start a PoolManager unlock through the executor.
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](0);
        vm.prank(address(0xBAD));
        vm.expectRevert(FlashExecutor.NotOwner.selector);
        ex.run(RH_POOL_MANAGER, FlashExecutor.LenderKind.UNIV4_POOL_MANAGER, WETH_ETH, 1 ether, steps, 0);
    }

    // ---------- A2: minimum-guaranteed-output chaining through the real router (no StepFailed) ----------
    // Sizing rule (same as the app's ExecutionMath.minOut): each leg is sized on the previous leg's
    // quoted output x (1 - slippage). Slippage here is 10 bps, FlashSettings.AUTO_SLIPPAGE_BPS.
    uint256 internal constant SLIPPAGE_BPS = 10;

    function _minOut(uint256 quotedOut) internal pure returns (uint256) {
        return (quotedOut * (10_000 - SLIPPAGE_BPS)) / 10_000;
    }

    function _quote(address quoter, address tokenIn, address tokenOut, uint24 fee, uint256 amountIn) internal returns (uint256) {
        (uint256 amountOut, , , ) = IQuoterV2(quoter).quoteExactInputSingle(
            IQuoterV2.QuoteExactInputSingleParams({
                tokenIn: tokenIn,
                tokenOut: tokenOut,
                amountIn: amountIn,
                fee: fee,
                sqrtPriceLimitX96: 0
            })
        );
        return amountOut;
    }

    function _swapStep(
        address router,
        address tokenIn,
        address tokenOut,
        uint24 fee,
        uint256 amountIn,
        uint256 amountOutMinimum,
        address executor
    ) internal pure returns (FlashExecutor.Step memory) {
        return FlashExecutor.Step({
            target: router,
            approveToken: tokenIn,
            approveSpender: router,
            approveAmount: amountIn,
            useFullBalance: false,
            amountOffset: 0,
            data: abi.encodeWithSelector(
                ISwapRouter02.exactInputSingle.selector,
                ISwapRouter02.ExactInputSingleParams({
                    tokenIn: tokenIn,
                    tokenOut: tokenOut,
                    fee: fee,
                    recipient: executor,
                    amountIn: amountIn,
                    amountOutMinimum: amountOutMinimum,
                    sqrtPriceLimitX96: 0
                })
            )
        });
    }

    struct RouteTest {
        string urlEnv;
        string defaultUrl;
        string blockEnv;
        address weth;
        address usdc;
        address usdt;
        address router;
        address quoter;
        uint256 legCount;
    }

    function _runRoute(RouteTest memory r) internal {
        _fork(r.urlEnv, r.defaultUrl, r.blockEnv);
        require(r.router.code.length > 0 && r.quoter.code.length > 0, "router or quoter missing");
        address[] memory allow = new address[](1);
        allow[0] = r.router;
        FlashExecutor ex = new FlashExecutor(allow);
        // Buffer covers the round-trip pool fees; it is swept back to the owner at the end.
        _fundWethByDeposit(r.weth, address(ex), 0.05 ether);

        address[4] memory toks = r.legCount == 2
            ? [r.weth, r.usdc, r.weth, r.weth]
            : [r.weth, r.usdc, r.usdt, r.weth];
        uint24[3] memory fees = [uint24(500), uint24(100), uint24(500)];
        uint256[3] memory amtIn;
        uint256[3] memory minOut;
        amtIn[0] = 1 ether;
        for (uint256 i = 0; i < r.legCount; i++) {
            uint256 q = _quote(r.quoter, toks[i], toks[i + 1], fees[i], amtIn[i]);
            require(q > 0, "quote is zero");
            // A2 Option 1: guarantee = quoted out x (1 - slippage); the next leg is sized on it.
            minOut[i] = _minOut(q);
            if (i + 1 < r.legCount) amtIn[i + 1] = minOut[i];
        }
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](r.legCount);
        for (uint256 i = 0; i < r.legCount; i++) {
            steps[i] = _swapStep(r.router, toks[i], toks[i + 1], fees[i], amtIn[i], minOut[i], address(ex));
        }

        // Same route with an unreachable minProfit reverts with InsufficientProfit. Run it first:
        // the revert rolls the fork back, so the successful run below starts from the quoted state.
        vm.expectRevert(abi.encodeWithSelector(FlashExecutor.InsufficientProfit.selector, 0, uint256(1 ether)));
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, r.weth, 1 ether, steps, 1 ether);

        uint256 ownerBefore = IERC20(r.weth).balanceOf(address(this));
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, r.weth, 1 ether, steps, 0);
        require(IERC20(r.weth).balanceOf(address(ex)) == 0, "executor must be empty after sweep");
        // Dust by design: the unspent (quoted - guaranteed) intermediate stays in the executor and is sweepable later.
        require(IERC20(r.usdc).balanceOf(address(ex)) < 10_000_000, "unexpected USDC dust in executor");
        if (r.legCount == 3) require(IERC20(r.usdt).balanceOf(address(ex)) < 10_000_000, "unexpected USDT dust in executor");
        uint256 ownerAfter = IERC20(r.weth).balanceOf(address(this));
        // The 0.05 WETH buffer is swept back to the owner minus the small route cost
        // (pool fees + dust), so the owner receives most of the buffer back, never a profit.
        require(ownerAfter > ownerBefore + 0.01 ether, "route lost more than the fee buffer");
        require(ownerAfter < ownerBefore + 0.05 ether, "route round trip should not profit at pool fees");
    }

    function testForkEthTwoLegRouteNoStepFailed() public {
        _runRoute(RouteTest("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK", WETH_ETH, USDC_ETH, USDT_ETH, SWAP_ROUTER02, QUOTER_V2_ETH, 2));
    }

    function testForkBaseTwoLegRouteNoStepFailed() public {
        _runRoute(RouteTest("BASE_RPC_URL", "https://base-rpc.publicnode.com", "BASE_FORK_BLOCK", WETH_BASE, USDC_BASE, USDT_BASE, SWAP_ROUTER02_BASE, QUOTER_V2_BASE, 2));
    }

    function testForkEthThreeLegRouteNoStepFailed() public {
        _runRoute(RouteTest("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK", WETH_ETH, USDC_ETH, USDT_ETH, SWAP_ROUTER02, QUOTER_V2_ETH, 3));
    }

    function testForkBaseThreeLegRouteNoStepFailed() public {
        _runRoute(RouteTest("BASE_RPC_URL", "https://base-rpc.publicnode.com", "BASE_FORK_BLOCK", WETH_BASE, USDC_BASE, USDT_BASE, SWAP_ROUTER02_BASE, QUOTER_V2_BASE, 3));
    }

    // ---------- Round 8: per-step full-balance sizing (A1) ----------
    // ExactInputSingle calldata layout (Uniswap SwapRouter02 IV3SwapRouter.sol):
    //   4-byte selector, then 7 ABI words: tokenIn, tokenOut, fee, recipient, amountIn, amountOutMinimum,
    //   sqrtPriceLimitX96. amountIn is word index 4 -> byte offset 4 + 4*32 = 132.
    uint256 internal constant EXACT_INPUT_SINGLE_AMOUNT_OFFSET = 132;

    function _fullBalanceSwapStep(
        address router,
        address tokenIn,
        address tokenOut,
        uint24 fee,
        uint256 amountOutMinimum,
        address executor
    ) internal pure returns (FlashExecutor.Step memory) {
        return FlashExecutor.Step({
            target: router,
            approveToken: tokenIn,
            approveSpender: router,
            approveAmount: 0,
            useFullBalance: true,
            amountOffset: EXACT_INPUT_SINGLE_AMOUNT_OFFSET,
            data: abi.encodeWithSelector(
                ISwapRouter02.exactInputSingle.selector,
                ISwapRouter02.ExactInputSingleParams({
                    tokenIn: tokenIn,
                    tokenOut: tokenOut,
                    fee: fee,
                    recipient: executor,
                    amountIn: 0, // overwritten by FlashExecutor with balanceOf(executor)
                    amountOutMinimum: amountOutMinimum,
                    sqrtPriceLimitX96: 0
                })
            )
        });
    }

    function _bestQuote(address quoter, address tokenIn, address tokenOut, uint256 amountIn)
        internal
        returns (uint256 bestOut, uint24 bestFee)
    {
        uint24[4] memory tiers = [uint24(100), uint24(500), uint24(3000), uint24(10000)];
        for (uint256 i = 0; i < 4; i++) {
            try IQuoterV2(quoter).quoteExactInputSingle(
                IQuoterV2.QuoteExactInputSingleParams({
                    tokenIn: tokenIn, tokenOut: tokenOut, amountIn: amountIn, fee: tiers[i], sqrtPriceLimitX96: 0
                })
            ) returns (uint256 out, uint160, uint32, uint256) {
                if (out > bestOut) { bestOut = out; bestFee = tiers[i]; }
            } catch {}
        }
    }

    /// @dev 2-leg full-balance route for any loan asset on any chain: leg 1 fixed loan amount,
    ///      leg 2 spends the exact balance leg 1 delivered (no minOut haircut). Asserts no StepFailed
    ///      and that the owner receives the swept result.
    function _runFullBalanceTwoLeg(RouteTest memory r, address asset, uint256 loanAmount, address lender, FlashExecutor.LenderKind kind) internal {
        _fork(r.urlEnv, r.defaultUrl, r.blockEnv);
        address[] memory allow = new address[](1);
        allow[0] = r.router;
        FlashExecutor ex = new FlashExecutor(allow);
        _fundToken(asset, address(ex), loanAmount / 50);

        FlashExecutor.Step[] memory steps = _fullBalanceSteps(r, asset, loanAmount, address(ex));
        uint256 ownerBefore = IERC20(asset).balanceOf(address(this));
        ex.run(lender, kind, asset, loanAmount, steps, 0);
        require(IERC20(asset).balanceOf(address(ex)) == 0, "executor must be empty after sweep");
        require(IERC20(r.weth).balanceOf(address(ex)) < 10_000 && IERC20(r.usdc).balanceOf(address(ex)) < 10_000, "unexpected intermediate dust after full-balance leg");
        require(IERC20(asset).balanceOf(address(this)) > ownerBefore, "buffer must be swept back to owner");
    }

    function _fullBalanceSteps(RouteTest memory r, address asset, uint256 loanAmount, address executor)
        internal
        returns (FlashExecutor.Step[] memory steps)
    {
        // Pair the loan asset with WETH (for a stable loan) or with USDC (for a WETH loan).
        address mid = (asset == r.weth) ? r.usdc : r.weth;
        (uint256 q1, uint24 fee1) = _bestQuote(r.quoter, asset, mid, loanAmount);
        require(q1 > 0, "no quote leg1");
        (uint256 q2, uint24 fee2) = _bestQuote(r.quoter, mid, asset, q1);
        require(q2 > 0, "no quote leg2");
        steps = new FlashExecutor.Step[](2);
        steps[0] = _swapStep(r.router, asset, mid, fee1, loanAmount, _minOut(q1), executor);
        steps[1] = _fullBalanceSwapStep(r.router, mid, asset, fee2, _minOut(q2), executor);
    }

    function _fundToken(address token, address to, uint256 amount) internal {
        if (token == WETH_ETH || token == WETH_BASE || token == WETH_ARB) {
            _fundWethByDeposit(token, to, amount);
            return;
        }
        // Pull from a live holder on the fork (Balancer Vault holds the loan asset), then transfer.
        // Low-level call: USDT transfer returns no data (non-standard ABI).
        address whale = BALANCER_V2;
        vm.prank(whale);
        (bool ok, bytes memory ret) = token.call(abi.encodeWithSelector(IERC20.transfer.selector, to, amount));
        require(ok && (ret.length == 0 || abi.decode(ret, (bool))), "whale transfer failed");
    }

    function testForkEthFullBalanceTwoLegWeth() public {
        _runFullBalanceTwoLeg(RouteTest("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK", WETH_ETH, USDC_ETH, USDT_ETH, SWAP_ROUTER02, QUOTER_V2_ETH, 2), WETH_ETH, 1 ether, BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2);
    }

    function testForkBaseFullBalanceTwoLegWeth() public {
        _runFullBalanceTwoLeg(RouteTest("BASE_RPC_URL", "https://base-rpc.publicnode.com", "BASE_FORK_BLOCK", WETH_BASE, USDC_BASE, USDT_BASE, SWAP_ROUTER02_BASE, QUOTER_V2_BASE, 2), WETH_BASE, 0.5 ether, BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2);
    }

    function testForkArbFullBalanceTwoLegWeth() public {
        _runFullBalanceTwoLeg(RouteTest("ARB_RPC_URL", "https://arb1.arbitrum.io/rpc", "ARB_FORK_BLOCK", WETH_ARB, USDC_ARB, USDT_ARB, SWAP_ROUTER02, QUOTER_V2_ARB, 2), WETH_ARB, 0.5 ether, BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2);
    }

    function _runFullBalanceUsdt(RouteTest memory r) internal {
        _fork(r.urlEnv, r.defaultUrl, r.blockEnv);
        address[] memory allow = new address[](1);
        allow[0] = r.router;
        FlashExecutor ex = new FlashExecutor(allow);
        _fundToken(r.usdt, address(ex), 2e6);
        (uint256 q1, uint24 fee1) = _bestQuote(r.quoter, r.usdt, r.weth, 100e6);
        require(q1 > 0, "no USDT leg1");
        (uint256 q2, uint24 fee2) = _bestQuote(r.quoter, r.weth, r.usdt, q1);
        require(q2 > 0, "no USDT leg2");
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](2);
        steps[0] = _swapStep(r.router, r.usdt, r.weth, fee1, 100e6, _minOut(q1), address(ex));
        steps[1] = _fullBalanceSwapStep(r.router, r.weth, r.usdt, fee2, _minOut(q2), address(ex));
        uint256 before = IERC20(r.usdt).balanceOf(address(this));
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, r.usdt, 100e6, steps, 0);
        require(IERC20(r.usdt).balanceOf(address(ex)) == 0, "USDT executor not empty");
        require(IERC20(r.usdt).balanceOf(address(this)) > before, "USDT buffer not swept");
    }

    function _runFullBalanceDaiEth() internal {
        _fork("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK");
        address[] memory allow = new address[](1);
        allow[0] = SWAP_ROUTER02;
        FlashExecutor ex = new FlashExecutor(allow);
        // Small size + generous buffer: round trip is not guaranteed profitable on-chain.
        uint256 loan = 100e18;
        uint256 buffer = 5e18;
        _fundToken(DAI_ETH, address(ex), buffer);
        (uint256 q1, uint24 fee1) = _bestQuote(QUOTER_V2_ETH, DAI_ETH, WETH_ETH, loan);
        require(q1 > 0, "no DAI leg1");
        (uint256 q2, uint24 fee2) = _bestQuote(QUOTER_V2_ETH, WETH_ETH, DAI_ETH, q1);
        require(q2 > 0, "no DAI leg2");
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](2);
        steps[0] = _swapStep(SWAP_ROUTER02, DAI_ETH, WETH_ETH, fee1, loan, _minOut(q1), address(ex));
        steps[1] = _fullBalanceSwapStep(SWAP_ROUTER02, WETH_ETH, DAI_ETH, fee2, _minOut(q2), address(ex));
        uint256 before = IERC20(DAI_ETH).balanceOf(address(this));
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, DAI_ETH, loan, steps, 0);
        require(IERC20(DAI_ETH).balanceOf(address(ex)) == 0, "DAI executor not empty");
        // Full-balance leg + sweep must settle exactly: owner gets whatever remains after repay.
        require(IERC20(DAI_ETH).balanceOf(address(this)) >= before, "DAI owner balance decreased");
    }

    function testForkEthFullBalanceDaiTwoLeg() public {
        _runFullBalanceDaiEth();
    }

    function testForkEthFullBalanceMultiAssetLoans() public {
        _runFullBalanceTwoLeg(RouteTest("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK", WETH_ETH, USDC_ETH, USDT_ETH, SWAP_ROUTER02, QUOTER_V2_ETH, 2), USDC_ETH, 100e6, BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2);
        _runFullBalanceUsdt(RouteTest("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK", WETH_ETH, USDC_ETH, USDT_ETH, SWAP_ROUTER02, QUOTER_V2_ETH, 2));
    }

    function testForkBaseFullBalanceMultiAssetLoanUsdc() public {
        _runFullBalanceTwoLeg(RouteTest("BASE_RPC_URL", "https://base-rpc.publicnode.com", "BASE_FORK_BLOCK", WETH_BASE, USDC_BASE, USDT_BASE, SWAP_ROUTER02_BASE, QUOTER_V2_BASE, 2), USDC_BASE, 100e6, BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2);
    }

    function testForkArbFullBalanceMultiAssetLoans() public {
        _runFullBalanceTwoLeg(RouteTest("ARB_RPC_URL", "https://arb1.arbitrum.io/rpc", "ARB_FORK_BLOCK", WETH_ARB, USDC_ARB, USDT_ARB, SWAP_ROUTER02, QUOTER_V2_ARB, 2), USDC_ARB, 100e6, BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2);
        _runFullBalanceUsdt(RouteTest("ARB_RPC_URL", "https://arb1.arbitrum.io/rpc", "ARB_FORK_BLOCK", WETH_ARB, USDC_ARB, USDT_ARB, SWAP_ROUTER02, QUOTER_V2_ARB, 2));
    }

    /// @dev 3-leg full-balance route: WETH -> USDC (fixed), USDC -> USDT (full balance),
    ///      USDT -> WETH (full balance). Asserts no StepFailed and no intermediate dust.
    function _runFullBalanceThreeLeg(RouteTest memory r) internal {
        _fork(r.urlEnv, r.defaultUrl, r.blockEnv);
        address[] memory allow = new address[](1);
        allow[0] = r.router;
        FlashExecutor ex = new FlashExecutor(allow);
        _fundWethByDeposit(r.weth, address(ex), 0.05 ether);
        (uint256 q1, uint24 fee1) = _bestQuote(r.quoter, r.weth, r.usdc, 1 ether);
        require(q1 > 0, "no tri leg1");
        (uint256 q2, uint24 fee2) = _bestQuote(r.quoter, r.usdc, r.usdt, q1);
        require(q2 > 0, "no tri leg2");
        (uint256 q3, uint24 fee3) = _bestQuote(r.quoter, r.usdt, r.weth, q2);
        require(q3 > 0, "no tri leg3");
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](3);
        steps[0] = _swapStep(r.router, r.weth, r.usdc, fee1, 1 ether, _minOut(q1), address(ex));
        steps[1] = _fullBalanceSwapStep(r.router, r.usdc, r.usdt, fee2, _minOut(q2), address(ex));
        steps[2] = _fullBalanceSwapStep(r.router, r.usdt, r.weth, fee3, _minOut(q3), address(ex));
        uint256 before = IERC20(r.weth).balanceOf(address(this));
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, r.weth, 1 ether, steps, 0);
        require(IERC20(r.weth).balanceOf(address(ex)) == 0, "tri executor not empty");
        require(IERC20(r.usdc).balanceOf(address(ex)) < 10_000 && IERC20(r.usdt).balanceOf(address(ex)) < 10_000, "unexpected tri dust");
        require(IERC20(r.weth).balanceOf(address(this)) > before, "tri buffer not swept");
    }

    function testForkEthFullBalanceThreeLeg() public {
        _runFullBalanceThreeLeg(RouteTest("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK", WETH_ETH, USDC_ETH, USDT_ETH, SWAP_ROUTER02, QUOTER_V2_ETH, 3));
    }

    function testForkBaseFullBalanceThreeLeg() public {
        _runFullBalanceThreeLeg(RouteTest("BASE_RPC_URL", "https://base-rpc.publicnode.com", "BASE_FORK_BLOCK", WETH_BASE, USDC_BASE, USDT_BASE, SWAP_ROUTER02_BASE, QUOTER_V2_BASE, 3));
    }

    function testForkArbFullBalanceThreeLeg() public {
        _runFullBalanceThreeLeg(RouteTest("ARB_RPC_URL", "https://arb1.arbitrum.io/rpc", "ARB_FORK_BLOCK", WETH_ARB, USDC_ARB, USDT_ARB, SWAP_ROUTER02, QUOTER_V2_ARB, 3));
    }

    /// @dev Leg 1 deliberately delivers LESS than its quote (price moved by a trade between quote and
    ///      run; minOut still satisfied). The full-balance leg 2 spends exactly what arrived, so no
    ///      StepFailed and the route completes.
    function testForkEthFullBalanceLeg1DeliversLessThanQuoted() public {
        _fork("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK");
        address[] memory allow = new address[](1);
        allow[0] = SWAP_ROUTER02;
        FlashExecutor ex = new FlashExecutor(allow);
        _fundWethByDeposit(WETH_ETH, address(ex), 0.05 ether);
        (uint256 q1, uint24 fee1) = _bestQuote(QUOTER_V2_ETH, WETH_ETH, USDC_ETH, 1 ether);
        (uint256 q2, uint24 fee2) = _bestQuote(QUOTER_V2_ETH, USDC_ETH, WETH_ETH, q1);
        require(q1 > 0 && q2 > 0, "quotes missing");

        // Move the pool price before the run: sell 2 WETH into the same pool from the owner account.
        _fundWethByDeposit(WETH_ETH, address(this), 2 ether);
        IERC20(WETH_ETH).approve(SWAP_ROUTER02, 2 ether);
        ISwapRouter02(SWAP_ROUTER02).exactInputSingle(
            ISwapRouter02.ExactInputSingleParams({
                tokenIn: WETH_ETH, tokenOut: USDC_ETH, fee: fee1, recipient: address(this),
                amountIn: 2 ether, amountOutMinimum: 0, sqrtPriceLimitX96: 0
            })
        );
        // With 10% slack on leg 1's minimum, leg 1 now delivers clearly less than the original quote
        // (q1) but still fills. Leg 2 is a fixed-amount leg that would revert if sized on q1;
        // the full-balance leg spends the real balance instead.
        uint256 min1 = (q1 * 90) / 100;
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](2);
        steps[0] = _swapStep(SWAP_ROUTER02, WETH_ETH, USDC_ETH, fee1, 1 ether, min1, address(ex));
        steps[1] = _fullBalanceSwapStep(SWAP_ROUTER02, USDC_ETH, WETH_ETH, fee2, (q2 * 80) / 100, address(ex));
        uint256 before = IERC20(WETH_ETH).balanceOf(address(this));
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ETH, 1 ether, steps, 0);
        require(IERC20(WETH_ETH).balanceOf(address(ex)) == 0, "executor not empty");
        require(IERC20(USDC_ETH).balanceOf(address(ex)) < 10_000, "full balance leg must not leave USDC dust");
        require(IERC20(WETH_ETH).balanceOf(address(this)) > before, "buffer not swept");
    }

    /// @dev exactInput full-balance offset test: SwapRouter02 exactInput amountIn word index 2 -> offset 68.
    function testForkEthFullBalanceExactInputOffset() public {
        _fork("ETH_RPC_URL", "https://ethereum-rpc.publicnode.com", "ETH_FORK_BLOCK");
        address[] memory allow = new address[](1);
        allow[0] = SWAP_ROUTER02;
        FlashExecutor ex = new FlashExecutor(allow);
        _fundWethByDeposit(WETH_ETH, address(ex), 0.05 ether);
        (uint256 q1, uint24 fee1) = _bestQuote(QUOTER_V2_ETH, WETH_ETH, USDC_ETH, 1 ether);
        (uint256 q2, ) = _bestQuote(QUOTER_V2_ETH, USDC_ETH, WETH_ETH, q1);
        require(q1 > 0 && q2 > 0, "quotes missing");
        bytes memory path = abi.encodePacked(USDC_ETH, uint24(fee1), WETH_ETH);
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](2);
        steps[0] = _swapStep(SWAP_ROUTER02, WETH_ETH, USDC_ETH, fee1, 1 ether, _minOut(q1), address(ex));
        steps[1] = FlashExecutor.Step({
            target: SWAP_ROUTER02,
            approveToken: USDC_ETH,
            approveSpender: SWAP_ROUTER02,
            approveAmount: 0,
            useFullBalance: true,
            // exactInput((bytes,address,uint256,uint256)): selector + [tuple offset, path offset,
            // recipient, amountIn, amountOutMinimum, path]. amountIn = 4 + 3*32 = 100.
            amountOffset: 100,
            data: abi.encodeWithSelector(
                ISwapRouter02.exactInput.selector,
                ISwapRouter02.ExactInputParams({
                    path: path,
                    recipient: address(ex),
                    amountIn: uint256(0),
                    amountOutMinimum: _minOut(q2)
                })
            )
        });
        uint256 before = IERC20(WETH_ETH).balanceOf(address(this));
        ex.run(BALANCER_V2, FlashExecutor.LenderKind.BALANCER_V2, WETH_ETH, 1 ether, steps, 0);
        require(IERC20(USDC_ETH).balanceOf(address(ex)) < 10_000, "exactInput full balance left USDC dust");
        require(IERC20(WETH_ETH).balanceOf(address(this)) > before, "buffer not swept");
    }

    // ---------- Round 8 local unit tests for the full-balance flag ----------
    function testLocalFullBalanceValidatesOffsetAndBalance() public {
        MockERC20 token = new MockERC20();
        MockAavePool pool = new MockAavePool();
        token.mint(address(pool), 100 ether);
        address[] memory allow = new address[](1);
        allow[0] = address(this);
        FlashExecutor ex = new FlashExecutor(allow);
        FlashExecutor.Step[] memory steps = new FlashExecutor.Step[](1);
        steps[0] = FlashExecutor.Step({
            target: address(this),
            approveToken: address(token),
            approveSpender: address(this),
            approveAmount: 0,
            useFullBalance: true,
            amountOffset: 4,
            data: abi.encodeWithSignature("swap(uint256)", uint256(0))
        });
        // Offset 4 + 32 > 36-byte calldata? data is 4 + 32 = 36 bytes, so valid range; use 8 to be out of range.
        steps[0].amountOffset = 8;
        vm.expectRevert(FlashExecutor.InvalidAmountOffset.selector);
        ex.run(address(pool), FlashExecutor.LenderKind.AAVE_V3, address(token), 10 ether, steps, 0);

        steps[0].amountOffset = 4;
        // Zero balance case: a token the executor has none of.
        MockERC20 other = new MockERC20();
        steps[0].approveToken = address(other);
        vm.expectRevert(FlashExecutor.ZeroBalance.selector);
        ex.run(address(pool), FlashExecutor.LenderKind.AAVE_V3, address(token), 10 ether, steps, 0);
    }

    function swap(uint256 amountIn) external pure returns (uint256) {
        return amountIn;
    }

    // ---------- Round 10 local unit tests: v2 flash swap, v3 flash, ERC-3156 callbacks ----------
    function _earnStep(address token, uint256 amount) internal view returns (FlashExecutor.Step[] memory steps) {
        steps = new FlashExecutor.Step[](1);
        steps[0] = FlashExecutor.Step({
            target: address(this),
            approveToken: address(0),
            approveSpender: address(0),
            approveAmount: 0,
            useFullBalance: false,
            amountOffset: 0,
            data: abi.encodeWithSignature("earn(address,uint256)", token, amount)
        });
    }

    function testLocalUniV2FlashSwapCallback() public {
        MockERC20 token = new MockERC20();
        MockERC20 other = new MockERC20();
        MockUniV2Pair pair = new MockUniV2Pair(address(token), address(other));
        token.mint(address(this), 20 ether);
        token.approve(address(pair), 20 ether);
        pair.fund(address(token), 20 ether);
        address[] memory allow = new address[](1);
        allow[0] = address(this);
        FlashExecutor ex = new FlashExecutor(allow);
        // Loan 10, earn 0.5: repayment is 10*1000/997+1 = 10.0301... so the run must fail minProfit
        // first; use earn 1 ether so net covers the 0.0301 fee.
        uint256 ownerBefore = token.balanceOf(address(this));
        uint256 profit = ex.run(address(pair), FlashExecutor.LenderKind.UNIV2_PAIR, address(token), 10 ether, _earnStep(address(token), 1 ether), 0);
        uint256 loan = 10 ether;
        uint256 fee = (loan * 1000) / 997 + 1 - loan;
        require(profit == 1 ether - fee, "v2 profit mismatch");
        require(token.balanceOf(address(ex)) == 0, "executor must be empty after sweep");
        require(token.balanceOf(address(pair)) >= 20 ether, "pair not repaid");
        require(token.balanceOf(address(this)) == ownerBefore + profit, "owner profit");
    }

    function testLocalUniV3FlashCallback() public {
        MockERC20 token = new MockERC20();
        MockERC20 other = new MockERC20();
        MockUniV3Pool pool = new MockUniV3Pool(address(other), address(token), 3000);
        token.mint(address(this), 20 ether);
        token.approve(address(pool), 20 ether);
        pool.fund(address(token), 20 ether);
        address[] memory allow = new address[](1);
        allow[0] = address(this);
        FlashExecutor ex = new FlashExecutor(allow);
        uint256 ownerBefore = token.balanceOf(address(this));
        uint256 profit = ex.run(address(pool), FlashExecutor.LenderKind.UNIV3_POOL, address(token), 10 ether, _earnStep(address(token), 1 ether), 0);
        uint256 loan = 10 ether;
        uint256 fee = (loan * uint256(3000) + 999_999) / 1_000_000;
        require(profit == 1 ether - fee, "v3 profit mismatch");
        require(token.balanceOf(address(ex)) == 0, "executor must be empty after sweep");
        require(token.balanceOf(address(pool)) >= 20 ether, "pool not repaid");
        require(token.balanceOf(address(this)) == ownerBefore + profit, "owner profit");
    }

    function testLocalERC3156FlashLoanCallback() public {
        MockERC20 token = new MockERC20();
        MockERC3156Lender lender = new MockERC3156Lender(0.02 ether);
        token.mint(address(this), 20 ether);
        token.approve(address(lender), 20 ether);
        lender.fund(address(token), 20 ether);
        address[] memory allow = new address[](1);
        allow[0] = address(this);
        FlashExecutor ex = new FlashExecutor(allow);
        uint256 ownerBefore = token.balanceOf(address(this));
        uint256 profit = ex.run(address(lender), FlashExecutor.LenderKind.ERC3156, address(token), 10 ether, _earnStep(address(token), 1 ether), 0);
        require(profit == 0.98 ether, "ERC3156 profit mismatch");
        require(token.balanceOf(address(ex)) == 0, "executor must be empty after sweep");
        require(token.balanceOf(address(lender)) >= 20 ether, "lender not repaid");
        require(token.balanceOf(address(this)) == ownerBefore + profit, "owner profit");
        // The exact approval was consumed by the lender's pull; no allowance is left behind.
        require(token.allowance(address(ex), address(lender)) == 0, "approval left behind");
    }

    function testLocalNewCallbacksRejectUnexpectedCaller() public {
        MockERC20 token = new MockERC20();
        address[] memory allow = new address[](1);
        allow[0] = address(this);
        FlashExecutor ex = new FlashExecutor(allow);
        bytes memory encoded = abi.encode(address(token), uint256(1), new FlashExecutor.Step[](0));
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.uniswapV2Call(address(ex), 0, 0, encoded);
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.uniswapV3FlashCallback(0, 0, encoded);
        vm.expectRevert(FlashExecutor.InvalidLender.selector);
        ex.onFlashLoan(address(ex), address(token), 1, 0, encoded);
    }
}
